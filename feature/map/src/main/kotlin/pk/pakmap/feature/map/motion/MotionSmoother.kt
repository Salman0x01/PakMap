package pk.pakmap.feature.map.motion

import pk.pakmap.core.location.Fix
import pk.pakmap.core.location.Geo
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Makes the car glide instead of jumping once per GPS reading.
 *
 * Between readings it predicts where the car is now (dead reckoning from last speed + heading).
 * At driving speed the shown car keeps rolling forward at the GPS speed, a little faster or
 * slower to close the gap to that prediction — it never moves backwards along the road.
 * (Head-unit GPS reports positions ~0.5–1 s late; pulling the car back to each reading made
 * it stop-and-go.) Sideways offsets are eased out. Slow or stopped: plain easing.
 * Pure math — unit-tested on the PC.
 */
class MotionSmoother {

    /** What to draw this frame. */
    data class Pose(val lat: Double, val lon: Double, val headingDeg: Float, val speedKmh: Float)

    private var fix: Fix? = null
    private var fixAtMs = 0L

    private var lat = 0.0
    private var lon = 0.0
    private var heading = 0f
    private var hasPose = false
    private var lastFrameMs = 0L
    private var hasFrame = false

    fun onFix(f: Fix, nowMs: Long) {
        val jumpM = if (hasPose) Geo.distanceM(lat, lon, f.lat, f.lon) else Double.MAX_VALUE
        if (jumpM > SNAP_DISTANCE_M) {
            // First fix, or position way off (e.g. after a tunnel): don't animate across the city.
            lat = f.lat
            lon = f.lon
            heading = f.headingDeg ?: heading
            hasPose = true
        }
        fix = f
        fixAtMs = nowMs
    }

    /** Advances the animation to [nowMs]. Returns null until the first fix. */
    fun frame(nowMs: Long): Pose? {
        val f = fix ?: return null
        val frameDt = if (!hasFrame) 0f else ((nowMs - lastFrameMs) / 1000f).coerceIn(0f, 0.25f)
        lastFrameMs = nowMs
        hasFrame = true

        // Predict current position from the last reading.
        val sinceFix = ((nowMs - fixAtMs) / 1000f).coerceIn(0f, MAX_PREDICT_SEC)
        val targetHeading = f.headingDeg ?: heading
        val mps = f.speedKmh / 3.6f
        val dist = mps * sinceFix
        val rad = Math.toRadians(targetHeading.toDouble())
        val targetLat = f.lat + dist * cos(rad) / M_PER_DEG_LAT
        val targetLon = f.lon + dist * sin(rad) / (M_PER_DEG_LAT * cos(Math.toRadians(f.lat)))

        val aPos = blend(frameDt, POSITION_TAU_SEC)
        val mPerDegLon = M_PER_DEG_LAT * cos(Math.toRadians(lat))
        val dEast = (targetLon - lon) * mPerDegLon
        val dNorth = (targetLat - lat) * M_PER_DEG_LAT
        val gapM = kotlin.math.hypot(dEast, dNorth)
        val predicting = (nowMs - fixAtMs) / 1000f < MAX_PREDICT_SEC // no reading for a while = stop rolling
        if (predicting && f.speedKmh >= ROLLING_KMH && gapM < MAX_ROLL_GAP_M) {
            // Split the gap into along-the-heading and sideways parts.
            val ux = sin(rad)
            val uy = cos(rad)
            val along = dEast * ux + dNorth * uy
            val crossE = dEast - along * ux
            val crossN = dNorth - along * uy
            // Roll at GPS speed: up to 60 % faster when behind, slower (down to a stop) when ahead.
            // Behind: catch up over ~1 s. Ahead (GPS dropout, overshoot): slow down sooner.
            val factor = (1.0 + along / (mps * if (along >= 0) CATCH_UP_SEC else EASE_OFF_SEC)).coerceIn(MIN_PACE, MAX_PACE)
            val step = mps * factor * frameDt
            lon += (step * ux + crossE * aPos) / mPerDegLon
            lat += (step * uy + crossN * aPos) / M_PER_DEG_LAT
        } else {
            lat += (targetLat - lat) * aPos
            lon += (targetLon - lon) * aPos
        }

        val aHead = blend(frameDt, HEADING_TAU_SEC)
        heading = Geo.normalize(heading + shortestDelta(heading, targetHeading) * aHead)

        return Pose(lat, lon, heading, f.speedKmh)
    }

    /** True when the shown pose has caught up and the car is standing still (frames can pause). */
    fun isSettled(): Boolean {
        val f = fix ?: return true
        if (f.speedKmh > 0f) return false
        val target = f.headingDeg
        val headingDone = target == null || Geo.headingDelta(heading, target) < 0.5f
        return headingDone && Geo.distanceM(lat, lon, f.lat, f.lon) < 0.3
    }

    private fun blend(dt: Float, tau: Float) = 1f - exp(-dt / tau)

    private fun shortestDelta(from: Float, to: Float): Float {
        var d = Geo.normalize(to) - Geo.normalize(from)
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        return d
    }

    private companion object {
        const val M_PER_DEG_LAT = 111_320.0
        const val SNAP_DISTANCE_M = 300.0

        /** Keep predicting for at most this long without a new reading (GPS dropouts). */
        const val MAX_PREDICT_SEC = 2f
        const val POSITION_TAU_SEC = 0.25f
        const val HEADING_TAU_SEC = 0.35f

        /** At or above this speed the car rolls continuously (never pulled back). */
        const val ROLLING_KMH = 8f
        /** Gaps bigger than this (bad reading, U-turn) are eased directly instead. */
        const val MAX_ROLL_GAP_M = 60.0
        /** Close the along-road gap over about this long. */
        const val CATCH_UP_SEC = 1.0
        /** Ahead of the GPS by this much time = stop rolling (prevents coasting on). */
        const val EASE_OFF_SEC = 0.3
        const val MIN_PACE = 0.0 // may stop (GPS dropout), never reverses
        const val MAX_PACE = 1.6
    }
}
