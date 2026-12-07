package pk.pakmap.feature.navigation

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import pk.pakmap.core.location.Fix
import pk.pakmap.core.location.Geo
import pk.pakmap.core.location.LatLon
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Calculates routes (BRouter in the app, a fake in tests). Blocking. */
fun interface Router {
    @Throws(RouteEngine.RoutingException::class)
    fun route(points: List<LatLon>, options: RouteEngine.Options): Route
}

/** Speaks prompts (text-to-speech in the app). */
interface Announcer {
    var isMuted: Boolean
    fun say(text: String)
}

/** Supplies road names for points (implemented with the offline map). */
interface RoadNameResolver {
    data class Query(val lat: Double, val lon: Double, val headingDeg: Float?)

    /** Resolves names off the main thread; [callback] runs on the main thread. */
    fun resolve(queries: List<Query>, callback: (List<String?>) -> Unit)
}

/**
 * One navigation from the car to a destination (optionally via stops):
 * plan → preview → guide (voice + progress) → re-route when needed → arrive.
 *
 * - All callbacks arrive on the main thread; routing runs on one background thread and
 *   results of superseded requests are dropped.
 * - While a re-route is calculating, guidance continues on the previous route.
 * - A failed calculation never leaves a stale state: guidance continues on the old route,
 *   or the preview stays, or the trip ends cleanly.
 *
 * Threads, clock and logging are injectable so the whole state machine is unit-tested.
 */
class NavigationSession(
    private val router: Router,
    private val speaker: Announcer,
    private val roadNames: RoadNameResolver?,
    private val background: Executor = defaultBackground(),
    private val postToMain: (Runnable) -> Unit = defaultMainPoster(),
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
    private val log: (String) -> Unit = { Log.i(TAG, it) },
) : AutoCloseable {

    enum class State { IDLE, CALCULATING, PREVIEW, NAVIGATING, ARRIVED }

    /** A named place on the trip. */
    data class Stop(val name: String, val position: LatLon)

    interface Listener {
        fun onStateChanged(state: State)
        fun onRoute(route: Route?)
        fun onProgress(progress: RouteTracker.Progress)
        fun onError(message: String)
    }

    var listener: Listener? = null
    var options = RouteEngine.Options()

    /** When false, leaving the route is only announced; the driver re-routes from the Trip panel. */
    var autoReroute = true
    private var offRouteAnnounced = false

    var state = State.IDLE
        private set
    var route: Route? = null
        private set
    /** Remaining stops, destination last. */
    val stops: List<Stop> get() = remainingStops.toList()
    val destination: Stop? get() = remainingStops.lastOrNull()

    private val remainingStops = ArrayList<Stop>()
    /** Route point index nearest each intermediate stop (same order as remainingStops). */
    private val viaIndices = ArrayList<Int>()
    private var tracker: RouteTracker? = null
    private val prompter = VoicePrompter()
    private var requestId = 0
    private var lastFix: Fix? = null
    private var lastRerouteAt = Long.MIN_VALUE / 2

    /** True while the car is being guided (also during a re-route calculation). */
    val isGuiding: Boolean
        get() = tracker != null && (state == State.NAVIGATING || state == State.CALCULATING)

    /** Plans a route from [from] through [stops] (destination last) and shows it as a preview. */
    fun plan(from: LatLon, stops: List<Stop>) {
        require(stops.isNotEmpty()) { "A trip needs a destination" }
        remainingStops.clear()
        remainingStops += stops
        tracker = null // a new trip: never fall back to guiding the old route
        calculate(from, startHeading = null, then = State.PREVIEW)
    }

    /** Adds a stop before the destination and re-plans (keeps guiding if navigating). */
    fun addStop(stop: Stop, from: LatLon) {
        if (remainingStops.isEmpty()) return plan(from, listOf(stop))
        remainingStops.add(remainingStops.size - 1, stop)
        calculate(from, lastFix?.headingDeg, then = if (tracker != null) State.NAVIGATING else State.PREVIEW)
    }

    /**
     * Removes stop [index] (destination = last). Removing the only stop ends the trip;
     * otherwise the route is recalculated.
     */
    fun removeStop(index: Int) {
        if (index !in remainingStops.indices) return
        if (remainingStops.size == 1) return stop()
        remainingStops.removeAt(index)
        recalculateNow()
    }

    /** Recalculates right away from the car's position (user request, option change). */
    fun recalculateNow() {
        if (remainingStops.isEmpty()) return
        val fix = lastFix
        val from = fix?.let { LatLon(it.lat, it.lon) } ?: route?.start ?: return
        lastRerouteAt = clock()
        calculate(from, fix?.headingDeg, then = if (tracker != null) State.NAVIGATING else State.PREVIEW)
    }

    fun start() {
        val r = route ?: return
        if (state != State.PREVIEW) return
        tracker = RouteTracker(r)
        prompter.reset()
        setState(State.NAVIGATING)
        speaker.say("Starting route. ${Instructions.spokenDistance(r.totalDistanceM)}, about ${spokenDuration(r.totalTimeS)}")
        lastFix?.let { onFix(it) }
    }

    fun setMuted(muted: Boolean) {
        speaker.isMuted = muted
    }

    fun stop() {
        log("Navigation stopped in $state")
        requestId++ // drop in-flight results
        remainingStops.clear()
        viaIndices.clear()
        route = null
        tracker = null
        listener?.onRoute(null)
        setState(State.IDLE)
    }

    fun onFix(fix: Fix) {
        lastFix = fix
        if (!isGuiding) return
        val t = tracker ?: return

        val p = t.update(fix)
        dropPassedStops(fix, p)
        listener?.onProgress(p)
        if (state == State.CALCULATING) return // new route on its way; keep showing progress only

        when {
            p.arrived && remainingStops.size <= 1 -> {
                speaker.say("You have arrived at your destination")
                tracker = null
                setState(State.ARRIVED)
            }
            p.offRoute -> reroute(fix)
            else -> {
                offRouteAnnounced = false
                prompter.onProgress(p, fix.speedKmh)?.let(speaker::say)
            }
        }
    }

    override fun close() {
        requestId++
        (background as? ExecutorService)?.shutdownNow()
    }

    private fun reroute(fix: Fix) {
        if (!autoReroute) {
            if (!offRouteAnnounced) {
                offRouteAnnounced = true
                speaker.say("You have left the route")
            }
            return
        }
        val now = clock()
        if (now - lastRerouteAt < REROUTE_MIN_INTERVAL_MS) return
        lastRerouteAt = now
        log("Off route, re-routing")
        speaker.say("Recalculating")
        rerouting = true
        calculate(LatLon(fix.lat, fix.lon), fix.headingDeg, then = State.NAVIGATING)
    }

    private fun calculate(from: LatLon, startHeading: Float?, then: State) {
        if (remainingStops.isEmpty()) {
            log("calculate() without stops ignored")
            return
        }
        val id = ++requestId
        val points = listOf(from) + remainingStops.map { it.position }
        val opts = options.copy(startHeadingDeg = startHeading)
        setState(State.CALCULATING)

        background.execute {
            val result: Result<Route> = try {
                Result.success(router.route(points, opts))
            } catch (e: RouteEngine.RoutingException) {
                Result.failure(e)
            } catch (e: Exception) {
                Result.failure(e)
            } catch (e: OutOfMemoryError) {
                Result.failure(RouteEngine.RoutingException("Route too long for this device's memory"))
            }
            postToMain(Runnable {
                if (id != requestId) return@Runnable // superseded by a newer request or stop()
                result.onSuccess { r ->
                    applyRoute(r, then)
                    resolveRoadNames(r, id)
                }.onFailure { e ->
                    log("Routing failed: ${e.message}")
                    listener?.onError(e.message ?: "No route found")
                    restoreAfterFailure()
                }
            })
        }
    }

    /** After a failed (re)calculation, go back to whatever is still valid — never a stale state. */
    private fun restoreAfterFailure() {
        when {
            route != null && tracker != null -> setState(State.NAVIGATING) // keep guiding on the old route
            route != null -> setState(State.PREVIEW)
            else -> stop()
        }
    }

    /** True while the route being calculated replaces one the driver left (missed turn). */
    private var rerouting = false

    private fun applyRoute(r: Route, then: State) {
        val wasReroute = rerouting
        rerouting = false
        route = r
        computeViaIndices(r)
        if (then == State.NAVIGATING) {
            tracker = RouteTracker(r)
            prompter.reset()
        }
        listener?.onRoute(r)
        setState(then)
        // After a missed turn the new route may begin by turning back. Never "turn around now":
        // keep going and turn where it is legal and safe (BRouter already prefers our direction).
        if (wasReroute && then == State.NAVIGATING && startsBehind(r, lastFix?.headingDeg)) {
            speaker.say("Make a U-turn when it is safe and allowed")
        }
        if (then == State.NAVIGATING) lastFix?.let { onFix(it) }
    }

    /** For each intermediate stop, the route point closest to it (searching forward in order). */
    private fun computeViaIndices(r: Route) {
        viaIndices.clear()
        var from = 0
        for (stop in remainingStops.dropLast(1)) {
            var best = from
            var bestD = Double.MAX_VALUE
            for (i in from until r.size) {
                val d = Geo.distanceM(r.lats[i], r.lons[i], stop.position.lat, stop.position.lon)
                if (d < bestD) {
                    bestD = d
                    best = i
                }
            }
            viaIndices += best
            from = best
        }
    }

    /**
     * A stop counts as reached when the car passes its point on the route (works even if the
     * stop itself is off the road), or comes within [STOP_REACHED_M] of it.
     */
    private fun dropPassedStops(fix: Fix, p: RouteTracker.Progress) {
        while (remainingStops.size > 1 && viaIndices.isNotEmpty()) {
            val stop = remainingStops[0]
            val passed = p.segment >= viaIndices[0] ||
                Geo.distanceM(fix.lat, fix.lon, stop.position.lat, stop.position.lon) < STOP_REACHED_M
            if (!passed) return
            remainingStops.removeAt(0)
            viaIndices.removeAt(0)
            speaker.say("You have reached ${stop.name}")
        }
    }

    /** Looks up the name of the road after each turn ("turn left onto Mall Road"). */
    private fun resolveRoadNames(r: Route, id: Int) {
        val resolver = roadNames ?: return
        val targets = r.maneuvers.filter { it.type != ManeuverType.ARRIVE }
        if (targets.isEmpty()) return
        val queries = targets.map { m ->
            // A point a little past the turn, on the new road, heading along it.
            val a = minOf(m.index + 1, r.size - 1)
            val b = minOf(m.index + 2, r.size - 1)
            val heading = if (a != b) Geo.bearingDeg(r.lats[a], r.lons[a], r.lats[b], r.lons[b]) else null
            RoadNameResolver.Query((r.lats[m.index] + r.lats[a]) / 2, (r.lons[m.index] + r.lons[a]) / 2, heading)
        }
        resolver.resolve(queries) { names ->
            if (id != requestId || route !== r) return@resolve
            val byIndex = targets.zip(names).associate { (m, n) -> m.index to n }
            val named = r.withManeuvers(r.maneuvers.map { m -> byIndex[m.index]?.let { m.copy(roadName = it) } ?: m })
            route = named
            tracker?.updateManeuvers(named) // keep progress
        }
    }

    private fun setState(s: State) {
        if (state == s) return
        log("Navigation $state -> $s (stops=${remainingStops.size})")
        state = s
        listener?.onStateChanged(s)
    }

    private fun spokenDuration(seconds: Double): String =
        Instructions.duration(seconds).replace("min", "minutes").replace(" h ", " hours ")

    companion object {
        private const val TAG = "PakMap"
        const val REROUTE_MIN_INTERVAL_MS = 8_000L
        private const val STOP_REACHED_M = 50.0
        /** Look this far along a new route to judge its starting direction. */
        private const val START_CHECK_M = 40.0
        /** A new route pointing more than this away from the car's heading means "turn back". */
        private const val TURN_BACK_DEG = 120f

        /**
         * True if [r] starts by going back the way the car came (e.g. after a missed U-turn
         * opening): the first [START_CHECK_M] point opposite to [headingDeg]. Unknown heading = false.
         */
        fun startsBehind(r: Route, headingDeg: Float?): Boolean {
            headingDeg ?: return false
            val i = r.cumDistM.indexOfFirst { it >= START_CHECK_M }.takeIf { it > 0 } ?: (r.size - 1)
            if (r.cumDistM[i] < 5.0) return false // too short to tell
            val bearing = Geo.bearingDeg(r.lats[0], r.lons[0], r.lats[i], r.lons[i])
            return Geo.headingDelta(bearing, headingDeg) > TURN_BACK_DEG
        }

        private fun defaultBackground(): Executor =
            Executors.newSingleThreadExecutor { r -> Thread(r, "pakmap-routing") }

        private fun defaultMainPoster(): (Runnable) -> Unit {
            val handler = Handler(Looper.getMainLooper())
            return { handler.post(it) }
        }
    }
}
