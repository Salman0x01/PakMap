package pk.pakmap.feature.logbook

import org.junit.Assert.assertEquals
import org.junit.Test
import pk.pakmap.core.location.Fix

class TripMeterTest {

    private val step = 10.0 / 111_320.0 // 10 m north

    private fun drive(m: TripMeter, from: Int, to: Int, kmh: Float, t0: Long = 0L) {
        for (i in from..to) m.onFix(Fix(34.0 + step * i, 71.5, t0 + i * 1000L, 5f, kmh, 0f))
    }

    @Test
    fun `average is distance over moving time`() {
        val m = TripMeter()
        drive(m, 0, 60, 36f) // 600 m in 60 s = 36 km/h
        assertEquals(600.0, m.state.distanceM, 2.0)
        assertEquals(36.0, m.state.averageKmh, 0.5)
        assertEquals(36f, m.state.maxKmh, 0.01f)
    }

    @Test
    fun `waiting at a signal does not lower the average or add distance`() {
        val m = TripMeter()
        drive(m, 0, 30, 36f)
        // 60 s stopped with small GPS jitter
        for (i in 31..90) m.onFix(Fix(34.0 + step * 30 + (i % 2) * 2e-6, 71.5, i * 1000L, 5f, 0f, 0f))
        assertEquals(300.0, m.state.distanceM, 2.0)
        assertEquals(36.0, m.state.averageKmh, 0.5)
    }

    @Test
    fun `reset starts from zero`() {
        val m = TripMeter()
        drive(m, 0, 20, 50f)
        m.reset(nowMs = 99_000L)
        assertEquals(0.0, m.state.distanceM, 0.0)
        assertEquals(0f, m.state.maxKmh, 0f)
        assertEquals(99_000L, m.state.sinceMs)
    }

    @Test
    fun `continues from a saved state`() {
        val m = TripMeter(TripMeter.State(distanceM = 1000.0, movingMs = 100_000L, maxKmh = 80f, sinceMs = 1L))
        drive(m, 0, 10, 36f, t0 = 200_000L)
        assertEquals(1100.0, m.state.distanceM, 2.0)
        assertEquals(80f, m.state.maxKmh, 0.01f)
    }
}
