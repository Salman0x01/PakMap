package pk.pakmap.feature.navigation

import btools.mapaccess.OsmNode
import btools.router.FormatJson
import btools.router.OsmNodeNamed
import btools.router.RoutingContext
import btools.router.RoutingEngine
import pk.pakmap.core.location.LatLon
import java.io.File

/**
 * Runs one BRouter calculation. No Android dependencies, so it is also exercised by a
 * PC test against the real Pakistan routing tiles.
 */
internal class BRouterRunner(
    /** Profiles to try in order: fastest first, then fallbacks (see [route]). */
    private val profiles: List<File>,
    private val segmentsDir: File,
    /** BRouter's node-cache budget. Long routes need more; see [RouteEngine]. */
    private val memoryClassMb: Int,
) {

    /**
     * Routes with the first profile; if BRouter's final refinement pass fails (seen with
     * some published tile builds, e.g. Lahore→Islamabad in Dec 2026, also on brouter.de),
     * retries with the next profile so the driver still gets a route.
     */
    @Throws(RouteEngine.RoutingException::class)
    fun route(points: List<LatLon>, options: RouteEngine.Options): Route {
        require(points.size >= 2) { "Need a start and a destination" }
        var lastError: RouteEngine.RoutingException? = null
        for (profile in profiles) {
            try {
                return routeWith(profile, points, options)
            } catch (e: RouteEngine.RoutingException) {
                lastError = e
                if (!e.retryable) throw e
            }
        }
        throw lastError ?: RouteEngine.RoutingException("No route found")
    }

    private fun routeWith(profile: File, points: List<LatLon>, options: RouteEngine.Options): Route {

        val rc = RoutingContext().apply {
            localFunction = profile.absolutePath
            // Profile parameters are numeric expressions (booleans as 0/1).
            keyValues = hashMapOf(
                // Locus-style hints include left/right exit codes.
                "turnInstructionMode" to "2",
                "avoid_toll" to options.avoidTolls.toFlag(),
                "avoid_motorways" to options.avoidMotorways.toFlag(),
            )
            memoryclass = memoryClassMb
            options.startHeadingDeg?.let {
                startDirection = it.toInt()
                startDirectionValid = true
            }
        }

        val waypoints = points.mapIndexed { i, p ->
            OsmNodeNamed(OsmNode(toILon(p.lon), toILat(p.lat))).apply {
                name = when (i) {
                    0 -> "from"
                    points.lastIndex -> "to"
                    else -> "via$i"
                }
            }
        }.toMutableList()

        val engine = RoutingEngine(null, null, segmentsDir, waypoints, rc).apply { quite = true }
        engine.doRun(MAX_RUNNING_TIME_MS)

        engine.errorMessage?.let { raw ->
            throw RouteEngine.RoutingException(friendlyError(raw), retryable = "re-tracking" in raw)
        }
        val track = engine.foundTrack ?: throw RouteEngine.RoutingException("No route found")
        if (track.nodes.size < 2) throw RouteEngine.RoutingException("No route found")
        return BRouterJson.parse(FormatJson(rc).format(track))
    }

    private fun friendlyError(raw: String): String = when {
        "from-position not mapped" in raw -> "Start is too far from a road"
        "to-position not mapped" in raw -> "Destination is too far from a road"
        "not mapped" in raw || "datafile" in raw -> "No routing data for this area"
        else -> "No route found ($raw)"
    }

    private companion object {
        const val MAX_RUNNING_TIME_MS = 60_000L

        fun Boolean.toFlag() = if (this) "1" else "0"

        fun toILon(lon: Double) = ((lon + 180.0) * 1_000_000.0 + 0.5).toInt()
        fun toILat(lat: Double) = ((lat + 90.0) * 1_000_000.0 + 0.5).toInt()
    }
}
