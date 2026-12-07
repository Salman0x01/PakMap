package pk.pakmap.core.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FixProcessorTest {

    // ~20 m north per step at Lahore latitude
    private val step = 20.0 / 111_320.0

    @Test
    fun `derives speed from movement when chip reports none`() {
        val p = FixProcessor()
        p.process(31.5, 74.3, 0, 5f, null, null)
        var fix: Fix? = null
        for (i in 1..6) fix = p.process(31.5 + step * i, 74.3, i * 1000L, 5f, null, null)
        assertEquals(72f, fix!!.speedKmh, 2f) // 20 m/s = 72 km/h
    }

    @Test
    fun `prefers chip speed when present`() {
        val p = FixProcessor()
        val fix = p.process(31.5, 74.3, 0, 5f, 25f, 90f)
        assertEquals(90f, fix!!.speedKmh, 0.1f)
        assertEquals(90f, fix.headingDeg!!, 0.1f)
    }

    @Test
    fun `rejects impossible jump`() {
        val p = FixProcessor()
        p.process(31.5, 74.3, 0, 5f, null, null)
        assertNull(p.process(31.6, 74.3, 1000, 5f, null, null)) // 11 km in 1 s
    }

    @Test
    fun `computes heading north when driving north`() {
        val p = FixProcessor()
        p.process(31.5, 74.3, 0, 5f, null, null)
        val fix = p.process(31.5 + step, 74.3, 1000, 5f, null, null)
        assertNotNull(fix!!.headingDeg)
        assertEquals(0f, Geo.headingDelta(fix.headingDeg!!, 0f), 1f)
    }

    @Test
    fun `keeps last heading while stopped`() {
        val p = FixProcessor()
        p.process(31.5, 74.3, 0, 5f, null, null)
        val moving = p.process(31.5 + step, 74.3, 1000, 5f, null, null)!!
        var stopped: Fix? = null
        for (i in 2..8) stopped = p.process(31.5 + step, 74.3, i * 1000L, 5f, null, null)
        assertEquals(0f, stopped!!.speedKmh, 0.01f)
        assertEquals(moving.headingDeg, stopped.headingDeg)
    }

    @Test
    fun `ignores duplicate timestamps`() {
        val p = FixProcessor()
        p.process(31.5, 74.3, 1000, 5f, null, null)
        assertNull(p.process(31.5, 74.3, 1000, 5f, null, null))
    }

    // --- Real head-unit cases (first test drive) ---

    /** Metres east as degrees of longitude at 34° N (Peshawar). */
    private fun east(m: Double) = m / (111_320.0 * Math.cos(Math.toRadians(34.0)))

    @Test
    fun `finds heading while creeping with no chip bearing`() {
        val p = FixProcessor()
        var fix: Fix? = null
        // 2 m per second east (7 km/h), chip gives no speed and no bearing.
        for (i in 0..6) fix = p.process(34.05, 71.5 + east(2.0 * i), i * 1000L, 5f, null, null)
        assertNotNull("heading after 12 m of creeping", fix!!.headingDeg)
        assertEquals(0f, Geo.headingDelta(fix.headingDeg!!, 90f), 3f)
        assertTrue("speed shows while creeping", fix.speedKmh > 4f)
    }

    @Test
    fun `starts with the heading the car was parked in`() {
        val p = FixProcessor()
        p.seedHeading(135f)
        val fix = p.process(34.05, 71.5, 0, 8f, null, null)
        assertEquals(135f, fix!!.headingDeg!!, 0.01f)
    }

    @Test
    fun `stale chip timestamps do not freeze speed`() {
        // Some head units repeat the same GPS time; the device clock still advances.
        val p = FixProcessor()
        var fix: Fix? = null
        for (i in 0..4) fix = p.process(34.05, 71.5 + east(5.0 * i), 42L, 5f, null, null, elapsedMs = i * 1000L)
        assertNotNull(fix)
        assertEquals(18f, fix!!.speedKmh, 1.5f) // 5 m/s
    }

    @Test
    fun `speed shows almost at once when pulling away`() {
        val p = FixProcessor()
        p.process(34.05, 71.5, 0, 5f, 0f, null)
        val fix = p.process(34.05, 71.5 + east(3.0), 1000, 5f, 3f, null) // chip: 3 m/s
        assertTrue("got ${fix!!.speedKmh}", fix.speedKmh >= 9f) // 10.8 km/h real
    }

    @Test
    fun `parked GPS noise shows no speed and does not turn the car`() {
        val p = FixProcessor()
        p.seedHeading(200f)
        val noise = listOf(0.0, 1.0, -0.8, 0.5, -1.2, 0.9, -0.4, 1.1)
        var fix: Fix? = null
        noise.forEachIndexed { i, d -> fix = p.process(34.05 + d / 111_320.0, 71.5 + east(-d), i * 1000L, 8f, 0f, null) }
        assertEquals(0f, fix!!.speedKmh, 0.01f)
        assertEquals(200f, fix!!.headingDeg!!, 0.01f)
    }

    @Test
    fun `fast chips (5 readings a second) still give the right speed`() {
        val p = FixProcessor()
        var fix: Fix? = null
        // 10 km/h = 2.78 m/s, a reading every 200 ms (0.56 m apart: below per-reading jitter).
        for (i in 0..15) fix = p.process(34.05, 71.5 + east(0.556 * i), i * 200L, 5f, null, null)
        assertEquals(10f, fix!!.speedKmh, 1.5f)
    }

    @Test
    fun `chip stuck at 0 kmh with a poor fix still shows real driving`() {
        // Seen on the emulator (and some chips): speed field always 0, accuracy 20 m.
        val p = FixProcessor()
        var fix: Fix? = null
        for (i in 0..5) fix = p.process(34.05, 71.5 + east(8.33 * i), i * 1000L, 20f, 0f, null)
        assertEquals(30f, fix!!.speedKmh, 3f)
    }

    @Test
    fun `chip bearing stuck at 0 does not turn the map north`() {
        val p = FixProcessor()
        var fix: Fix? = null
        for (i in 0..5) fix = p.process(34.05, 71.5 + east(8.33 * i), i * 1000L, 20f, 8.33f, 0f)
        assertEquals(0f, Geo.headingDelta(fix!!.headingDeg!!, 90f), 3f) // driving east
    }
}
