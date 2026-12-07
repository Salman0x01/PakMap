package pk.pakmap.feature.logbook

import pk.pakmap.core.location.Fix
import pk.pakmap.core.location.Geo

/**
 * A trip computer counter, like the car's "Trip A": distance, driving time, average and top
 * speed. Average speed = distance / time actually moving (stops at signals don't drag it down,
 * as on most car trip computers). Pure logic; persistence is the caller's job via [state].
 */
class TripMeter(state: State = State()) {

    data class State(
        val distanceM: Double = 0.0,
        val movingMs: Long = 0L,
        val maxKmh: Float = 0f,
        val sinceMs: Long = 0L,
    ) {
        val averageKmh: Double get() = if (movingMs < MIN_AVG_MS) 0.0 else distanceM / (movingMs / 1000.0) * 3.6
    }

    var state = state
        private set

    private var last: Fix? = null

    fun onFix(fix: Fix) {
        val prev = last
        last = fix
        if (state.sinceMs == 0L) state = state.copy(sinceMs = fix.timeMs)
        if (prev == null) return
        val dtMs = fix.timeMs - prev.timeMs
        if (dtMs <= 0 || dtMs > MAX_GAP_MS) return // GPS gap: don't invent distance
        if (fix.speedKmh < MOVING_KMH) return // parked: GPS noise is not distance
        val d = Geo.distanceM(prev.lat, prev.lon, fix.lat, fix.lon)
        state = state.copy(
            distanceM = state.distanceM + d,
            movingMs = state.movingMs + dtMs,
            maxKmh = maxOf(state.maxKmh, fix.speedKmh),
        )
    }

    fun reset(nowMs: Long) {
        state = State(sinceMs = nowMs)
        last = null
    }

    private companion object {
        const val MOVING_KMH = 3f
        const val MAX_GAP_MS = 10_000L
        /** No average until a few seconds of driving (avoids silly first values). */
        const val MIN_AVG_MS = 5_000L
    }
}
