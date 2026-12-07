package pk.pakmap.feature.logbook

import pk.pakmap.core.database.TripPoint
import pk.pakmap.core.database.TripStats
import pk.pakmap.core.location.Fix
import pk.pakmap.core.location.Geo

/**
 * Records trips automatically — no buttons to press while driving.
 *
 * - A trip starts once the car is actually moving (≥ [START_KMH] for [START_FIXES] readings).
 * - Points are thinned (every [MIN_POINT_DIST_M] m or [MAX_POINT_INTERVAL_MS]) and written in batches.
 * - A trip ends after [STOP_TIMEOUT_MS] standing still, or when GPS has been silent for
 *   [GAP_TIMEOUT_MS] (panel was switched off — next movement begins a new trip).
 */
class TripRecorder(
    private val store: TripStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    /** Live summary for the screen. */
    data class Status(val recording: Boolean, val distanceM: Double)

    private var tripId: Long? = null
    private var movingCount = 0
    private var lastFix: Fix? = null
    private var lastRecorded: Fix? = null
    private var stoppedSince: Long? = null
    private var overspeeding = false

    private var distanceM = 0.0
    private var movingTimeMs = 0L
    private var maxSpeedKmh = 0f
    private var overspeedCount = 0

    private val pending = ArrayList<TripPoint>()
    private var lastFlushAt = 0L

    val status: Status get() = Status(tripId != null, distanceM)

    fun onFix(fix: Fix, isOverspeed: Boolean) {
        val prev = lastFix
        if (tripId != null && prev != null && fix.timeMs - prev.timeMs > GAP_TIMEOUT_MS) {
            endTrip(prev.timeMs)
        }
        lastFix = fix

        val id = tripId ?: run {
            movingCount = if (fix.speedKmh >= START_KMH) movingCount + 1 else 0
            if (movingCount < START_FIXES) return
            startTrip(fix)
        }

        accumulate(prev, fix, isOverspeed)
        maybeRecord(fix, isOverspeed)

        stoppedSince = if (fix.speedKmh < START_KMH) stoppedSince ?: fix.timeMs else null
        val since = stoppedSince
        if (since != null && fix.timeMs - since >= STOP_TIMEOUT_MS) {
            endTrip(fix.timeMs)
            return
        }

        if (pending.size >= FLUSH_POINTS || clock() - lastFlushAt >= FLUSH_INTERVAL_MS) flush(id)
    }

    /** Writes buffered points (call when the app goes to background). */
    fun flush() {
        tripId?.let { flush(it) }
    }

    /** Ends the current trip, e.g. when the app is closed for good. */
    fun close() {
        lastFix?.let { if (tripId != null) endTrip(it.timeMs) }
    }

    private fun startTrip(fix: Fix): Long {
        val id = fix.timeMs
        tripId = id
        distanceM = 0.0
        movingTimeMs = 0
        maxSpeedKmh = 0f
        overspeedCount = 0
        overspeeding = false
        lastRecorded = null
        stoppedSince = null
        lastFlushAt = clock()
        store.startTrip(id, fix.timeMs)
        return id
    }

    private fun accumulate(prev: Fix?, fix: Fix, isOverspeed: Boolean) {
        if (prev != null && lastRecorded != null) {
            val dt = fix.timeMs - prev.timeMs
            if (dt in 1..GAP_TIMEOUT_MS) {
                if (fix.speedKmh >= START_KMH) {
                    distanceM += Geo.distanceM(prev.lat, prev.lon, fix.lat, fix.lon)
                    movingTimeMs += dt
                }
            }
        }
        if (fix.speedKmh > maxSpeedKmh) maxSpeedKmh = fix.speedKmh
        if (isOverspeed && !overspeeding) overspeedCount++
        overspeeding = isOverspeed
    }

    private fun maybeRecord(fix: Fix, isOverspeed: Boolean) {
        val last = lastRecorded
        val due = last == null ||
            fix.timeMs - last.timeMs >= MAX_POINT_INTERVAL_MS ||
            Geo.distanceM(last.lat, last.lon, fix.lat, fix.lon) >= MIN_POINT_DIST_M
        if (!due) return
        pending += TripPoint(fix.timeMs, fix.lat, fix.lon, fix.speedKmh, fix.headingDeg, isOverspeed)
        lastRecorded = fix
    }

    private fun flush(id: Long) {
        if (pending.isNotEmpty()) {
            store.appendPoints(id, ArrayList(pending), stats())
            pending.clear()
        }
        lastFlushAt = clock()
    }

    private fun endTrip(endedAt: Long) {
        val id = tripId ?: return
        flush(id)
        store.endTrip(id, endedAt, stats())
        tripId = null
        movingCount = 0
        stoppedSince = null
    }

    private fun stats() = TripStats(distanceM, movingTimeMs / 1000, maxSpeedKmh, overspeedCount)

    companion object {
        const val START_KMH = 8f
        const val START_FIXES = 3
        const val MIN_POINT_DIST_M = 25.0
        const val MAX_POINT_INTERVAL_MS = 10_000L
        const val STOP_TIMEOUT_MS = 5 * 60_000L
        const val GAP_TIMEOUT_MS = 10 * 60_000L
        const val FLUSH_POINTS = 20
        const val FLUSH_INTERVAL_MS = 30_000L
    }
}
