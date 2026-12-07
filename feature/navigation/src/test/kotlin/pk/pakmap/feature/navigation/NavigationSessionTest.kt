package pk.pakmap.feature.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import pk.pakmap.core.location.Fix
import pk.pakmap.core.location.LatLon
import pk.pakmap.feature.navigation.NavigationSession.State
import pk.pakmap.feature.navigation.NavigationSession.Stop

/** The navigation state machine, with a fake router and a manually-run background queue. */
class NavigationSessionTest {

    // Peshawar, Warsak Road area. Tests drive straight north.
    private val lat0 = 34.0479
    private val lon0 = 71.5209
    private val mPerDegLat = 110_574.0
    private fun north(m: Double) = lat0 + m / mPerDegLat
    private fun east(m: Double) = lon0 + m / (111_320.0 * Math.cos(Math.toRadians(lat0)))

    /** Straight-line legs through all points; can be told to fail. */
    private inner class FakeRouter : Router {
        var calls = 0
        var lastPoints: List<LatLon> = emptyList()
        var fail = false
        override fun route(points: List<LatLon>, options: RouteEngine.Options): Route {
            calls++
            lastPoints = points
            if (fail) throw RouteEngine.RoutingException("No route found")
            // 10 m resolution so tracking is realistic
            val pts = ArrayList<LatLon>()
            for (leg in 0 until points.size - 1) {
                val a = points[leg]
                val b = points[leg + 1]
                val n = maxOf(1, (a.distanceTo(b) / 10).toInt())
                for (i in 0 until n) pts += LatLon(a.lat + (b.lat - a.lat) * i / n, a.lon + (b.lon - a.lon) * i / n)
            }
            pts += points.last()
            return Route.of(pts, null, listOf(Maneuver(pts.lastIndex, ManeuverType.ARRIVE)))
        }
    }

    private class FakeSpeaker : Announcer {
        override var isMuted = false
        val said = ArrayList<String>()
        override fun say(text: String) { said += text }
    }

    private class Recorder : NavigationSession.Listener {
        val states = ArrayList<State>()
        var route: Route? = null
        var progressCount = 0
        val errors = ArrayList<String>()
        override fun onStateChanged(state: State) { states += state }
        override fun onRoute(route: Route?) { this.route = route }
        override fun onProgress(progress: RouteTracker.Progress) { progressCount++ }
        override fun onError(message: String) { errors += message }
    }

    private val queue = ArrayDeque<Runnable>()
    private var now = 1_000_000L
    private lateinit var router: FakeRouter
    private lateinit var speaker: FakeSpeaker
    private lateinit var rec: Recorder
    private lateinit var session: NavigationSession

    @Before
    fun setUp() {
        router = FakeRouter()
        speaker = FakeSpeaker()
        rec = Recorder()
        session = NavigationSession(
            router, speaker, roadNames = null,
            background = { queue.addLast(it) },
            postToMain = { it.run() },
            clock = { now },
            log = { },
        )
        session.listener = rec
    }

    private fun runBackground() {
        while (queue.isNotEmpty()) queue.removeFirst().run()
    }

    private fun fix(northM: Double, eastM: Double = 0.0, heading: Float? = 0f, speed: Float = 40f) =
        Fix(north(northM), east(eastM), now, 5f, speed, heading)

    private val start = LatLon(lat0, lon0)
    private val dest = Stop("Mathra", LatLon(north(2000.0), lon0))

    private fun startNavigation() {
        session.onFix(fix(0.0))
        session.plan(start, listOf(dest))
        runBackground()
        session.start()
    }

    @Test
    fun `plan shows a preview, start begins guidance`() {
        session.plan(start, listOf(dest))
        assertEquals(State.CALCULATING, session.state)
        runBackground()
        assertEquals(State.PREVIEW, session.state)
        assertNotNull(rec.route)
        session.start()
        assertEquals(State.NAVIGATING, session.state)
        assertTrue(speaker.said.last().startsWith("Starting route"))
    }

    @Test
    fun `failed plan ends cleanly with an error`() {
        router.fail = true
        session.plan(start, listOf(dest))
        runBackground()
        assertEquals(State.IDLE, session.state)
        assertNull(session.route)
        assertEquals(1, rec.errors.size)
    }

    @Test
    fun `leaving the route re-routes once, and guidance continues meanwhile`() {
        startNavigation()
        val callsBefore = router.calls
        // 200 m east of the route, several fixes
        repeat(5) { now += 1000; session.onFix(fix(300.0, eastM = 200.0)) }
        assertEquals(State.CALCULATING, session.state)
        assertTrue("still guiding while calculating", session.isGuiding)
        val progressBefore = rec.progressCount
        now += 1000
        session.onFix(fix(310.0, eastM = 200.0))
        assertTrue("progress keeps flowing during re-route", rec.progressCount > progressBefore)
        runBackground()
        assertEquals(callsBefore + 1, router.calls) // throttled: exactly one re-route
        assertEquals(State.NAVIGATING, session.state)
        assertTrue(speaker.said.contains("Recalculating"))
    }

    @Test
    fun `with auto re-route off, leaving the route is announced once and not recalculated`() {
        startNavigation()
        session.autoReroute = false
        val calls = router.calls
        repeat(8) { now += 10_000; session.onFix(fix(300.0, eastM = 200.0)) }
        assertEquals(calls, router.calls)
        assertEquals(1, speaker.said.count { it == "You have left the route" })
        assertEquals(State.NAVIGATING, session.state)
    }

    @Test
    fun `failed re-route keeps guiding on the old route`() {
        startNavigation()
        val oldRoute = session.route
        router.fail = true
        repeat(5) { now += 1000; session.onFix(fix(300.0, eastM = 200.0)) }
        runBackground()
        assertEquals(State.NAVIGATING, session.state)
        assertTrue(session.isGuiding)
        assertEquals(oldRoute, session.route)
        assertEquals(1, rec.errors.size)
    }

    @Test
    fun `adding a stop routes through it, before the destination`() {
        startNavigation()
        val coffee = Stop("Chai", LatLon(north(800.0), east(30.0)))
        session.addStop(coffee, start)
        runBackground()
        assertEquals(listOf("Chai", "Mathra"), session.stops.map { it.name })
        assertEquals(coffee.position, router.lastPoints[1])
        assertEquals(State.NAVIGATING, session.state)
    }

    @Test
    fun `an off-road stop counts as reached once passed`() {
        startNavigation()
        // Stop 150 m off the road: the car never gets within 50 m of the pin itself.
        session.addStop(Stop("Pump", LatLon(north(800.0), east(150.0))), start)
        runBackground()
        assertEquals(2, session.stops.size)
        for (m in 0..1200 step 20) {
            now += 1000
            // Router's straight legs go via the pin; drive along that geometry.
            val r = session.route!!
            val p = r.point(minOf(m / 10, r.size - 1))
            session.onFix(Fix(p.lat, p.lon, now, 5f, 40f, null))
        }
        assertEquals(listOf("Mathra"), session.stops.map { it.name })
        assertTrue(speaker.said.any { it == "You have reached Pump" })
    }

    @Test
    fun `removing the via stop re-routes, removing the last stop ends the trip`() {
        startNavigation()
        session.addStop(Stop("Chai", LatLon(north(800.0), lon0)), start)
        runBackground()
        session.removeStop(0)
        runBackground()
        assertEquals(listOf("Mathra"), session.stops.map { it.name })
        assertEquals(State.NAVIGATING, session.state)
        session.removeStop(0)
        assertEquals(State.IDLE, session.state)
        assertNull(rec.route)
    }

    @Test
    fun `arrives at the destination and stops guiding`() {
        startNavigation()
        now += 1000
        session.onFix(fix(1995.0))
        assertEquals(State.ARRIVED, session.state)
        assertFalse(session.isGuiding)
        val calls = router.calls
        repeat(5) { now += 1000; session.onFix(fix(2300.0, eastM = 300.0)) }
        assertEquals("no re-route after arrival", calls, router.calls)
    }

    @Test
    fun `stale results are dropped, newest request wins`() {
        session.plan(start, listOf(Stop("A", LatLon(north(500.0), lon0))))
        session.plan(start, listOf(Stop("B", LatLon(north(900.0), lon0))))
        runBackground()
        assertEquals("B", session.destination!!.name)
        assertEquals(north(900.0), rec.route!!.end.lat, 1e-9)
    }

    @Test
    fun `stop during calculation ignores the late result`() {
        session.plan(start, listOf(dest))
        session.stop()
        runBackground()
        assertEquals(State.IDLE, session.state)
        assertNull(session.route)
    }

    @Test
    fun `never routes without stops`() {
        session.recalculateNow()
        runBackground()
        assertEquals(0, router.calls)
        assertEquals(State.IDLE, session.state)
    }
}
