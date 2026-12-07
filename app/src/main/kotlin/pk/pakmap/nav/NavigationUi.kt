package pk.pakmap.nav

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.CheckBox
import android.widget.TextView
import android.widget.Toast
import pk.pakmap.R
import pk.pakmap.core.location.Fix
import pk.pakmap.core.location.LatLon
import pk.pakmap.feature.map.MapController
import pk.pakmap.feature.navigation.Instructions
import pk.pakmap.feature.navigation.Maneuver
import pk.pakmap.feature.navigation.ManeuverType
import pk.pakmap.feature.navigation.NavigationSession
import pk.pakmap.feature.navigation.NavigationSession.State
import pk.pakmap.feature.navigation.Route
import pk.pakmap.feature.navigation.RouteTracker
import pk.pakmap.ui.ManeuverIconView
import pk.pakmap.ui.ManeuverIcons
import pk.pakmap.ui.TripPanel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Connects a [NavigationSession] to the map and the on-screen controls:
 * route preview (Start / + Stop / ✕), turn card + map turn badge, trip ETA chip,
 * trip panel (stops, add/remove, re-route, overview, avoid tolls), end and mute buttons.
 */
class NavigationUi(
    private val activity: Activity,
    private val session: NavigationSession,
    private val map: MapController,
    private val currentPosition: () -> LatLon?,
    /** Called when the user wants to add a stop (open search in add-stop mode). */
    private val onAddStopRequested: () -> Unit,
) : NavigationSession.Listener {

    private val routeCard: View = activity.findViewById(R.id.route_card)
    private val routeTitle: TextView = activity.findViewById(R.id.route_title)
    private val routeStats: TextView = activity.findViewById(R.id.route_stats)
    private val avoidTolls: CheckBox = activity.findViewById(R.id.avoid_tolls)
    private val maneuverCard: View = activity.findViewById(R.id.maneuver_card)
    private val maneuverIcon: ManeuverIconView = activity.findViewById(R.id.maneuver_icon)
    private val maneuverDistance: TextView = activity.findViewById(R.id.maneuver_distance)
    private val maneuverText: TextView = activity.findViewById(R.id.maneuver_text)
    private val tripChip: TextView = activity.findViewById(R.id.trip_chip)
    private val calculating: View = activity.findViewById(R.id.calculating)
    private val endButton: View = activity.findViewById(R.id.btn_end_nav)
    private val muteButton: TextView = activity.findViewById(R.id.btn_mute)
    private val tripButton: View = activity.findViewById(R.id.btn_trip)
    private val searchButton: View = activity.findViewById(R.id.btn_search)
    private val roadName: View = activity.findViewById(R.id.road_name)
    private val tripPanel = TripPanel(activity.findViewById(R.id.trip_panel), TripActions())

    private val ui = Handler(Looper.getMainLooper())
    private val clock = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val badgeSizePx = (46 * activity.resources.displayMetrics.density).toInt()
    private var pendingStops: List<NavigationSession.Stop>? = null
    private var lastTrimAt = 0L
    private var lastProgress: RouteTracker.Progress? = null
    private var muted = false
    private var updatingTolls = false
    private var badgeKey: Any? = null

    init {
        session.listener = this
        activity.findViewById<View>(R.id.btn_start).setOnClickListener { session.start() }
        activity.findViewById<View>(R.id.btn_add_stop).setOnClickListener { onAddStopRequested() }
        activity.findViewById<View>(R.id.btn_cancel_route).setOnClickListener { session.stop() }
        endButton.setOnClickListener { session.stop() }
        muteButton.setOnClickListener { setMuted(!muted) }
        tripButton.setOnClickListener { openTripPanel() }
        avoidTolls.setOnCheckedChangeListener { _, checked -> if (!updatingTolls) setAvoidTolls(checked) }
    }

    val isActive: Boolean get() = session.state != State.IDLE

    /** Closes the trip panel if open; returns true if it did (for the back key). */
    fun closePanels(): Boolean {
        if (!tripPanel.isShown) return false
        tripPanel.hide()
        return true
    }

    /** Plans a route to [name] at [position] (shows the preview). */
    fun navigateTo(name: String, position: LatLon) = plan(listOf(NavigationSession.Stop(name, position)))

    /** Adds a stop before the destination (or starts a trip if none). */
    fun addStop(name: String, position: LatLon) {
        val from = currentPosition()
        if (session.destination == null || from == null) return navigateTo(name, position)
        session.addStop(NavigationSession.Stop(name, position), from)
    }

    fun onFix(fix: Fix) {
        pendingStops?.let { stops ->
            pendingStops = null
            session.plan(LatLon(fix.lat, fix.lon), stops)
        }
        session.onFix(fix)
    }

    // --- NavigationSession.Listener ------------------------------------------

    override fun onStateChanged(state: State) {
        val hasRoute = session.route != null
        // Keeps the turn card up during a re-route calculation.
        val guiding = session.isGuiding || state == State.ARRIVED

        calculating.visibility = if (state == State.CALCULATING) View.VISIBLE else View.GONE
        routeCard.visibility = if (state == State.PREVIEW) View.VISIBLE else View.GONE
        maneuverCard.visibility = if (guiding) View.VISIBLE else View.GONE
        tripChip.visibility = if (guiding) View.VISIBLE else View.GONE
        endButton.visibility = if (state != State.IDLE) View.VISIBLE else View.GONE
        muteButton.visibility = if (guiding) View.VISIBLE else View.GONE
        tripButton.visibility = if (state != State.IDLE && hasRoute) View.VISIBLE else View.GONE
        searchButton.visibility = if (guiding || state == State.PREVIEW) View.GONE else View.VISIBLE
        if (state == State.PREVIEW) roadName.visibility = View.GONE
        if (state == State.IDLE) {
            tripPanel.hide()
            map.setTurnBadge(null, null, null)
            map.setTurnArrow(null)
        }

        when (state) {
            State.PREVIEW -> map.showRouteOverview()
            State.NAVIGATING -> map.recenter()
            State.ARRIVED -> {
                maneuverIcon.setManeuver(Maneuver(0, ManeuverType.ARRIVE))
                maneuverDistance.setText(R.string.arrived)
                maneuverText.text = session.destination?.name ?: ""
                map.setTurnBadge(null, null, null)
                map.setTurnArrow(null)
                ui.postDelayed({ if (session.state == State.ARRIVED) session.stop() }, ARRIVED_CLEAR_MS)
            }
            else -> Unit
        }
        refreshTripPanel()
    }

    override fun onRoute(route: Route?) {
        if (route == null) {
            map.clearRoute()
            return
        }
        lastTrimAt = 0L // trim the new route right away
        map.showRoute(route.lats, route.lons, session.stops.map { it.position })
        // Showing a route clears the overlay's turn badge/arrow: draw them again on the next fix.
        badgeKey = null
        val dest = session.destination?.name ?: ""
        val viaStops = session.stops.size - 1
        routeTitle.text = activity.getString(R.string.route_to, dest).let {
            if (viaStops > 0) activity.getString(R.string.route_via, it, viaStops) else it
        }
        routeStats.text = summary(route.totalTimeS, route.totalDistanceM)
        refreshTripPanel()
    }

    override fun onProgress(progress: RouteTracker.Progress) {
        lastProgress = progress
        val next = progress.nextManeuver
        maneuverIcon.setManeuver(next)
        maneuverDistance.text = Instructions.distance(progress.distanceToManeuverM)
        maneuverText.text = next?.let(Instructions::full) ?: ""
        tripChip.text = activity.getString(
            R.string.trip_chip,
            eta(progress.remainingS),
            Instructions.duration(progress.remainingS),
            Instructions.distance(progress.remainingM),
        )
        updateTurnBadge(next)

        val now = SystemClock.elapsedRealtime()
        if (now - lastTrimAt > TRIM_INTERVAL_MS) {
            lastTrimAt = now
            map.trimRoute(progress.segment, progress.snappedLat, progress.snappedLon)
        }
    }

    override fun onError(message: String) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
    }

    // --- Trip panel -------------------------------------------------------------

    private inner class TripActions : TripPanel.Callbacks {
        override fun onRemoveStop(index: Int) = session.removeStop(index)
        override fun onAddStop() = onAddStopRequested()
        override fun onReroute() = session.recalculateNow()
        override fun onOverview() = map.showRouteOverview()
        override fun onAvoidTolls(avoid: Boolean) = setAvoidTolls(avoid)
    }

    private fun openTripPanel() {
        refreshTripPanel()
        tripPanel.show()
    }

    private fun refreshTripPanel() {
        val p = lastProgress
        val r = session.route
        val text = when {
            p != null && session.state == State.NAVIGATING -> summary(p.remainingS, p.remainingM)
            r != null -> summary(r.totalTimeS, r.totalDistanceM)
            else -> ""
        }
        tripPanel.update(session.stops, text, session.options.avoidTolls)
    }

    private fun setAvoidTolls(avoid: Boolean) {
        if (session.options.avoidTolls == avoid) return
        session.options = session.options.copy(avoidTolls = avoid)
        updatingTolls = true
        avoidTolls.isChecked = avoid
        updatingTolls = false
        session.recalculateNow()
    }

    // --- helpers -------------------------------------------------------------

    private fun updateTurnBadge(next: Maneuver?) {
        val route = session.route
        if (next == null || route == null || next.type == ManeuverType.ARRIVE) {
            badgeKey = null
            map.setTurnBadge(null, null, null)
            map.setTurnArrow(null)
            return
        }
        val key = Triple(next.index, next.type, route.size)
        if (key == badgeKey) return // bitmap only rebuilt when the next turn changes
        badgeKey = key
        map.setTurnBadge(key, route.point(next.index), ManeuverIcons.badge(next, badgeSizePx))
        // Straight-on hints need no arrow on the road.
        map.setTurnArrow(if (next.type == ManeuverType.STRAIGHT) null else next.index)
    }

    private fun plan(stops: List<NavigationSession.Stop>) {
        val from = currentPosition()
        if (from == null) {
            pendingStops = stops
            Toast.makeText(activity, R.string.no_gps_for_route, Toast.LENGTH_LONG).show()
            return
        }
        session.plan(from, stops)
    }

    private fun setMuted(mute: Boolean) {
        muted = mute
        session.setMuted(mute)
        muteButton.setText(if (mute) R.string.btn_sound_off else R.string.btn_sound_on)
    }

    private fun summary(seconds: Double, meters: Double) = activity.getString(
        R.string.trip_summary, Instructions.duration(seconds), Instructions.distance(meters), eta(seconds),
    )

    private fun eta(remainingS: Double): String =
        clock.format(Date(System.currentTimeMillis() + (remainingS * 1000).toLong()))

    private companion object {
        const val TRIM_INTERVAL_MS = 3_000L
        const val ARRIVED_CLEAR_MS = 10_000L
    }
}
