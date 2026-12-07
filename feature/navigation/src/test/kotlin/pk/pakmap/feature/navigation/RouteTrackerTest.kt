package pk.pakmap.feature.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pk.pakmap.core.location.Fix
import pk.pakmap.core.location.LatLon

class RouteTrackerTest {

    // L-shaped route: 1000 m north, then turn right, 1000 m east.
    private val lat0 = 31.5
    private val lon0 = 74.3
    private val dLat = 1000.0 / 110_574.0
    private val dLon = 1000.0 / (111_320.0 * Math.cos(Math.toRadians(lat0)))
    private val route = Route.of(
        listOf(LatLon(lat0, lon0), LatLon(lat0 + dLat, lon0), LatLon(lat0 + dLat, lon0 + dLon)),
        doubleArrayOf(0.0, 100.0, 200.0),
        listOf(Maneuver(1, ManeuverType.TURN_RIGHT), Maneuver(2, ManeuverType.ARRIVE)),
    )

    private fun fix(lat: Double, lon: Double, heading: Float? = 0f, t: Long = 0) =
        Fix(lat, lon, t, 5f, 50f, heading)

    @Test
    fun `halfway up the first leg`() {
        val p = RouteTracker(route).update(fix(lat0 + dLat / 2, lon0))
        assertEquals(0, p.segment)
        assertEquals(500.0, p.travelledM, 5.0)
        assertEquals(1500.0, p.remainingM, 5.0)
        assertEquals(150.0, p.remainingS, 1.0)
        assertEquals(ManeuverType.TURN_RIGHT, p.nextManeuver!!.type)
        assertEquals(500.0, p.distanceToManeuverM, 5.0)
        assertFalse(p.offRoute)
    }

    @Test
    fun `small GPS offset still snaps to the route`() {
        val p = RouteTracker(route).update(fix(lat0 + dLat / 2, lon0 + dLon * 0.015)) // ~15 m east
        assertEquals(15.0, p.distanceFromRouteM, 2.0)
        assertFalse(p.offRoute)
    }

    @Test
    fun `off route only after several fixes far away`() {
        val tracker = RouteTracker(route)
        fun far(t: Long) = fix(lat0 + dLat / 2, lon0 + dLon * 0.2, t = t) // ~200 m away, 1 fix/s
        assertFalse(tracker.update(far(0)).offRoute)
        assertFalse(tracker.update(far(1000)).offRoute)
        assertTrue(tracker.update(far(2000)).offRoute)
    }

    @Test
    fun `after the turn the next maneuver is arrival`() {
        val p = RouteTracker(route).update(fix(lat0 + dLat, lon0 + dLon / 2, heading = 90f))
        assertEquals(1, p.segment)
        assertEquals(ManeuverType.ARRIVE, p.nextManeuver!!.type)
        assertEquals(500.0, p.distanceToManeuverM, 5.0)
    }

    @Test
    fun `arrives at the end`() {
        val p = RouteTracker(route).update(fix(lat0 + dLat, lon0 + dLon * 0.99, heading = 90f))
        assertTrue(p.arrived)
        assertFalse(p.offRoute)
    }

    @Test
    fun `driving the wrong way triggers re-route`() {
        val tracker = RouteTracker(route)
        var offRoute = false
        repeat(6) { i -> offRoute = tracker.update(fix(lat0 + dLat / 2, lon0, heading = 180f, t = i * 1000L)).offRoute }
        assertTrue(offRoute)
    }

    @Test
    fun `a fast GPS burst far away is not yet off route`() {
        // 5 readings in 1 s (head-unit chips can send several per second): a glitch, not a missed turn.
        val tracker = RouteTracker(route)
        var offRoute = false
        repeat(5) { i -> offRoute = tracker.update(fix(lat0 + dLat / 2, lon0 + dLon * 0.2, t = i * 200L)).offRoute }
        assertFalse(offRoute)
    }

    @Test
    fun `a new route that starts behind the car is detected (missed U-turn)`() {
        // Car heading north; the new route starts by going south (back to the U-turn opening).
        val back = Route.of(
            listOf(LatLon(lat0 + dLat, lon0), LatLon(lat0, lon0)),
            doubleArrayOf(0.0, 100.0),
            listOf(Maneuver(1, ManeuverType.ARRIVE)),
        )
        assertTrue(NavigationSession.startsBehind(back, headingDeg = 0f))
        assertFalse(NavigationSession.startsBehind(route, headingDeg = 0f)) // same direction
        assertFalse(NavigationSession.startsBehind(back, headingDeg = null)) // unknown heading
    }
}
