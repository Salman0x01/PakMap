package pk.pakmap.feature.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePrompterTest {

    private val turn = Maneuver(5, ManeuverType.TURN_LEFT, roadName = "Mall Road")

    private fun progress(d: Double, m: Maneuver = turn, then: Maneuver? = null) = RouteTracker.Progress(
        segment = 0, snappedLat = 0.0, snappedLon = 0.0, distanceFromRouteM = 0.0,
        travelledM = 0.0, remainingM = 5000.0, remainingS = 300.0,
        nextManeuver = m, distanceToManeuverM = d, thenManeuver = then,
        offRoute = false, arrived = false,
    )

    @Test
    fun `early then final prompt, each once`() {
        val v = VoicePrompter()
        assertNull(v.onProgress(progress(1200.0), 60f))
        assertEquals("In 800 meters, turn left onto Mall Road", v.onProgress(progress(790.0), 60f))
        assertNull(v.onProgress(progress(600.0), 60f))
        assertEquals("Turn left onto Mall Road now", v.onProgress(progress(95.0), 60f))
        assertNull(v.onProgress(progress(40.0), 60f))
    }

    @Test
    fun `mentions a quick follow-up maneuver`() {
        val v = VoicePrompter()
        val text = v.onProgress(progress(30.0, then = Maneuver(6, ManeuverType.KEEP_RIGHT)), 30f)!!
        assertTrue(text, text.endsWith("now, then keep right"))
    }

    @Test
    fun `new maneuver gets its own prompts`() {
        val v = VoicePrompter()
        v.onProgress(progress(30.0), 30f)
        val next = Maneuver(9, ManeuverType.ROUNDABOUT, exit = 2)
        assertEquals("In 250 meters, at the roundabout, take the second exit", v.onProgress(progress(260.0, next), 30f))
    }

    @Test
    fun `arrival prompt`() {
        val v = VoicePrompter()
        assertEquals("You have arrived at your destination",
            v.onProgress(progress(20.0, Maneuver(20, ManeuverType.ARRIVE)), 20f))
    }
}
