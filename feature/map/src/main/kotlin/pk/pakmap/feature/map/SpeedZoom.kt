package pk.pakmap.feature.map

/**
 * How close the follow camera is at each speed: close in town and when stopped (you see the
 * junction you are at), smoothly further out as you speed up (you see further ahead), like
 * Google Maps / GTA. Linear between the points; values are 2D zoom levels (3D adds one).
 */
internal object SpeedZoom {

    /** (km/h, zoom) pairs, speed ascending. */
    private val CURVE = listOf(
        0.0 to 17.0,   // stopped / crawling: close, matches the recenter view
        15.0 to 17.0,
        40.0 to 16.4,  // city traffic
        70.0 to 15.6,  // main roads
        100.0 to 14.9, // highway
        130.0 to 14.4, // motorway
    )

    fun zoomFor(speedKmh: Float): Double {
        val v = speedKmh.toDouble().coerceAtLeast(0.0)
        if (v >= CURVE.last().first) return CURVE.last().second
        val i = CURVE.indexOfLast { it.first <= v }
        val (v0, z0) = CURVE[i]
        val (v1, z1) = CURVE[i + 1]
        return z0 + (z1 - z0) * (v - v0) / (v1 - v0)
    }
}

/**
 * Keeps the follow zoom calm: speed is averaged over a few seconds and the zoom only moves in
 * quarter-level steps, at most every [MIN_STEP_MS]. Every zoom change makes the whole 3D map
 * re-render, so a camera that "breathes" with each speed reading is laggy on a head unit.
 */
internal class CalmZoom {

    /** Current 2D zoom target. */
    var zoom = SpeedZoom.zoomFor(0f)
        private set

    private var avgKmh = 0.0
    private var lastMs = 0L
    private var lastChangeMs = 0L

    /** Feed each GPS fix; returns true when the target zoom changed. */
    fun update(speedKmh: Float, nowMs: Long): Boolean {
        val dt = if (lastMs == 0L) 0.0 else ((nowMs - lastMs) / 1000.0).coerceIn(0.0, 5.0)
        lastMs = nowMs
        avgKmh += (speedKmh - avgKmh) * (1 - kotlin.math.exp(-dt / AVG_TAU_SEC))
        if (dt == 0.0) avgKmh = speedKmh.toDouble()
        val wanted = Math.round(SpeedZoom.zoomFor(avgKmh.toFloat()) / STEP) * STEP
        if (kotlin.math.abs(wanted - zoom) < STEP - 1e-9 || nowMs - lastChangeMs < MIN_STEP_MS) return false
        zoom = wanted
        lastChangeMs = nowMs
        return true
    }

    private companion object {
        const val AVG_TAU_SEC = 4.0
        const val STEP = 0.25
        const val MIN_STEP_MS = 3_000L
    }
}
