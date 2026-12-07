package pk.pakmap.feature.logbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pk.pakmap.core.database.TripPoint
import pk.pakmap.core.database.TripStats
import pk.pakmap.core.location.Fix

class TripRecorderTest {

    private class FakeStore : TripStore {
        val started = mutableListOf<Long>()
        val points = mutableListOf<TripPoint>()
        val ended = mutableListOf<Pair<Long, TripStats>>()
        override fun startTrip(tripId: Long, startedAt: Long) { started += tripId }
        override fun appendPoints(tripId: Long, points: List<TripPoint>, stats: TripStats) { this.points += points }
        override fun endTrip(tripId: Long, endedAt: Long, stats: TripStats) { ended += tripId to stats }
    }

    private val step = 20.0 / 111_320.0 // 20 m north
    private var now = 0L
    private val store = FakeStore()
    private val rec = TripRecorder(store) { now }

    private fun drive(seconds: Int, kmh: Float = 72f, startIndex: Int = 0, over: Boolean = false) {
        for (i in 0 until seconds) {
            now += 1000
            rec.onFix(Fix(31.5 + step * (startIndex + i), 74.3, now, 5f, kmh, 0f), over)
        }
    }

    private fun stand(seconds: Int, atIndex: Int) {
        for (i in 0 until seconds) {
            now += 1000
            rec.onFix(Fix(31.5 + step * atIndex, 74.3, now, 5f, 0f, 0f), false)
        }
    }

    @Test
    fun `does not start a trip while parked`() {
        stand(60, 0)
        assertTrue(store.started.isEmpty())
        assertFalse(rec.status.recording)
    }

    @Test
    fun `starts after sustained movement and measures distance`() {
        drive(61)
        assertEquals(1, store.started.size)
        assertTrue(rec.status.recording)
        // 3 fixes to confirm movement, then ~58 x 20 m
        assertEquals(1160.0, rec.status.distanceM, 60.0)
    }

    @Test
    fun `ends trip after five minutes standing still`() {
        drive(30)
        stand(5 * 60 + 2, 30)
        assertEquals(1, store.ended.size)
        assertFalse(rec.status.recording)
        assertTrue(store.points.isNotEmpty())
    }

    @Test
    fun `counts each overspeed episode once`() {
        drive(10)
        drive(5, over = true, startIndex = 10)
        drive(5, startIndex = 15)
        drive(5, over = true, startIndex = 20)
        rec.close()
        assertEquals(2, store.ended.single().second.overspeedCount)
    }

    @Test
    fun `long GPS silence splits trips`() {
        drive(20)
        now += TripRecorder.GAP_TIMEOUT_MS + 1000
        drive(20, startIndex = 100)
        assertEquals(1, store.ended.size)
        assertEquals(2, store.started.size)
    }
}
