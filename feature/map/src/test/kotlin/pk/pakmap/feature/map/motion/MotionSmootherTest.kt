package pk.pakmap.feature.map.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pk.pakmap.core.location.Fix
import pk.pakmap.core.location.Geo

class MotionSmootherTest {

    private val lat0 = 31.55
    private val lon0 = 74.33

    @Test
    fun `nothing to draw before first fix`() {
        assertNull(MotionSmoother().frame(0))
    }

    @Test
    fun `moves continuously between fixes instead of jumping`() {
        val s = MotionSmoother()
        s.onFix(Fix(lat0, lon0, 0, 5f, 72f, 0f), 0) // 20 m/s north
        var prevLat = s.frame(0)!!.lat
        // 30 fps for one second: every frame must advance north a little.
        for (i in 1..30) {
            val pose = s.frame(i * 33L)!!
            assertTrue("frame $i moved", pose.lat > prevLat)
            prevLat = pose.lat
        }
        val moved = Geo.distanceM(lat0, lon0, prevLat, lon0)
        assertTrue("moved $moved m", moved in 10.0..21.0) // 20 m/s for 1 s
    }

    @Test
    fun `stops predicting after a GPS dropout`() {
        val s = MotionSmoother()
        s.onFix(Fix(lat0, lon0, 0, 5f, 72f, 0f), 0)
        var pose = s.frame(0)!!
        for (i in 1..300) pose = s.frame(i * 33L)!! // 10 s, no new fix
        val moved = Geo.distanceM(lat0, lon0, pose.lat, pose.lon)
        assertEquals(40.0, moved, 3.0) // capped at 2 s of prediction
    }

    @Test
    fun `turns smoothly the short way round`() {
        val s = MotionSmoother()
        s.onFix(Fix(lat0, lon0, 0, 5f, 30f, 350f), 0)
        s.frame(0)
        s.onFix(Fix(lat0, lon0, 1000, 5f, 30f, 10f), 1000)
        val h = s.frame(1033)!!.headingDeg
        // Must pass through north (≈355..360/0..5), not swing back through 180.
        assertTrue("heading $h", Geo.headingDelta(h, 0f) < 12f)
    }

    @Test
    fun `snaps on a big jump`() {
        val s = MotionSmoother()
        s.onFix(Fix(lat0, lon0, 0, 5f, 0f, 0f), 0)
        s.frame(0)
        s.onFix(Fix(lat0 + 0.05, lon0, 1000, 5f, 0f, 0f), 1000) // 5.5 km away
        assertEquals(lat0 + 0.05, s.frame(1033)!!.lat, 1e-6)
    }

    @Test
    fun `settles when parked`() {
        val s = MotionSmoother()
        s.onFix(Fix(lat0, lon0, 0, 5f, 0f, null), 0)
        for (i in 0..60) s.frame(i * 33L)
        assertTrue(s.isSettled())
    }

    @Test
    fun `late GPS readings at speed never pull the car backwards`() {
        // 60 km/h north. Each reading arrives ~0.7 s late, i.e. behind where the car is drawn.
        val s = MotionSmoother()
        val mps = 60 / 3.6
        val mPerDeg = 111_320.0
        var prevLat = Double.NEGATIVE_INFINITY
        var minStep = Double.MAX_VALUE
        for (sec in 0 until 10) {
            val reportedM = mps * (sec - 0.7).coerceAtLeast(0.0)
            s.onFix(Fix(lat0 + reportedM / mPerDeg, lon0, sec * 1000L, 5f, 60f, 0f), sec * 1000L)
            for (f in 0 until 30) {
                val lat = s.frame(sec * 1000L + f * 33L)!!.lat
                if (prevLat != Double.NEGATIVE_INFINITY) minStep = minOf(minStep, (lat - prevLat) * mPerDeg)
                prevLat = lat
            }
        }
        assertTrue("car moved backwards by ${-minStep} m in a frame", minStep >= -0.01)
    }

    @Test
    fun `speed on screen stays steady between readings (no stop-and-go)`() {
        val s = MotionSmoother()
        val mPerDeg = 111_320.0
        val mps = 60 / 3.6
        var prev = 0.0
        val steps = ArrayList<Double>()
        for (sec in 0 until 8) {
            val reportedM = mps * (sec - 0.7).coerceAtLeast(0.0)
            s.onFix(Fix(lat0 + reportedM / mPerDeg, lon0, sec * 1000L, 5f, 60f, 0f), sec * 1000L)
            for (f in 0 until 30) {
                val lat = s.frame(sec * 1000L + f * 33L)!!.lat
                if (sec >= 3) steps += (lat - prev) * mPerDeg
                prev = lat
            }
        }
        // After settling, every frame moves; none of them a near-standstill.
        val expected = mps * 0.033
        assertTrue("min frame step ${steps.minOrNull()} m (expected ~$expected)", steps.minOrNull()!! > expected * 0.4)
    }
}

