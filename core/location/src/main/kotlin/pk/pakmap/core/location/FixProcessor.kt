package pk.pakmap.core.location

/**
 * Turns raw GPS readings into clean [Fix]es:
 * - uses the chip's speed when available, otherwise distance / time between readings
 *   (many head-unit GPS modules report no speed),
 * - times readings with the device's monotonic clock, not the chip's timestamp (head-unit
 *   chips often send stale or repeated GPS times, which froze speed at 0),
 * - rejects impossible jumps (multipath in cities / under bridges),
 * - reacts quickly when pulling away and smooths otherwise, so the display doesn't flicker,
 * - finds the heading even when creeping: from the chip's bearing when moving, else from the
 *   direction of the last few metres driven; keeps it while stopped (no spinning arrow), and
 *   starts from the heading saved at the end of the last drive ([seedHeading]).
 */
class FixProcessor {

    private var last: Fix? = null
    private var lastElapsedMs = 0L
    private var seed: Float? = null

    /** Where the current heading was measured from; the next heading is measured from here. */
    private var anchorLat = 0.0
    private var anchorLon = 0.0
    private var hasAnchor = false

    /** Heading to assume until the car has moved (e.g. the direction it was parked in). */
    fun seedHeading(deg: Float?) {
        seed = deg?.let(Geo::normalize)
    }

    /**
     * @param timeMs wall-clock time stored with the fix (trips, logs)
     * @param elapsedMs monotonic time of the reading, used for speed and ordering
     */
    fun process(
        lat: Double,
        lon: Double,
        timeMs: Long,
        accuracyM: Float,
        chipSpeedMps: Float?,
        chipBearingDeg: Float?,
        elapsedMs: Long = timeMs,
    ): Fix? {
        val prev = last
        val dtSec = if (prev != null) (elapsedMs - lastElapsedMs) / 1000f else 0f
        if (prev != null && dtSec <= 0f) return null // duplicate / out-of-order reading

        val movedM = if (prev != null) Geo.distanceM(prev.lat, prev.lon, lat, lon).toFloat() else 0f
        val fresh = prev != null && dtSec <= MAX_GAP_SEC

        // Reject teleports: faster than any car could go between two readings.
        if (fresh && movedM / dtSec * 3.6f > MAX_PLAUSIBLE_KMH) return null

        // Speed from positions is measured over >= ~1 s windows, so it works whether the chip
        // sends 1 or 10 readings a second. Position noise while parked must not show as speed:
        // only count real movement; if the chip itself says 0 km/h, believe it unless we moved
        // more than the position error.
        if (!fresh || !hasSpeedRef) {
            setSpeedRef(lat, lon, elapsedMs)
            derivedKmh = 0f
        }
        val windowSec = (elapsedMs - speedRefMs) / 1000f
        if (windowSec >= SPEED_WINDOW_SEC) {
            val windowM = Geo.distanceM(speedRefLat, speedRefLon, lat, lon).toFloat()
            val minMoveM = if (chipSpeedMps == 0f) (accuracyM * CHIP_ZERO_SHARE).coerceIn(JITTER_M, CHIP_ZERO_MAX_M) else JITTER_M
            derivedKmh = if (windowM >= minMoveM) windowM / windowSec * 3.6f else 0f
            setSpeedRef(lat, lon, elapsedMs)
        }
        val rawKmh = when {
            chipSpeedMps != null && chipSpeedMps > 0f -> chipSpeedMps * 3.6f
            else -> derivedKmh
        }.coerceIn(0f, MAX_PLAUSIBLE_KMH)

        val speedKmh = if (!fresh) {
            rawKmh
        } else {
            val alpha = if (rawKmh > prev!!.speedKmh) SPEED_RISE else SPEED_FALL
            prev.speedKmh + alpha * (rawKmh - prev.speedKmh)
        }.let { if (it < STOPPED_KMH) 0f else it }

        val heading = heading(lat, lon, accuracyM, speedKmh, chipBearingDeg, prev)
        lastElapsedMs = elapsedMs
        return Fix(lat, lon, timeMs, accuracyM, speedKmh, heading).also { last = it }
    }

    private var derivedKmh = 0f
    private var speedRefLat = 0.0
    private var speedRefLon = 0.0
    private var speedRefMs = 0L
    private var hasSpeedRef = false

    private fun setSpeedRef(lat: Double, lon: Double, ms: Long) {
        speedRefLat = lat
        speedRefLon = lon
        speedRefMs = ms
        hasSpeedRef = true
    }

    private fun heading(
        lat: Double,
        lon: Double,
        accuracyM: Float,
        speedKmh: Float,
        chipBearingDeg: Float?,
        prev: Fix?,
    ): Float? {
        val known = prev?.headingDeg ?: seed
        if (!hasAnchor) setAnchor(lat, lon)

        // 1. The chip's bearing is good once really moving. Exactly 0 means "unknown" on many
        //    chips (and the emulator), so it is ignored: rule 2 covers true north.
        if (chipBearingDeg != null && chipBearingDeg != 0f && speedKmh >= CHIP_BEARING_MIN_KMH) {
            setAnchor(lat, lon)
            return Geo.normalize(chipBearingDeg)
        }

        // 2. Direction of the ground covered since the last heading: works when creeping too.
        //    Needs more distance with a poor fix or while showing 0 km/h, so noise can't turn it.
        var needM = maxOf(HEADING_MIN_MOVE_M, accuracyM * ACCURACY_SHARE).coerceAtMost(HEADING_MAX_MOVE_M)
        if (speedKmh == 0f) needM *= STOPPED_FACTOR
        if (Geo.distanceM(anchorLat, anchorLon, lat, lon) >= needM) {
            val deg = Geo.bearingDeg(anchorLat, anchorLon, lat, lon)
            setAnchor(lat, lon)
            return deg
        }

        // 3. Otherwise keep what we had (stopped at a signal, or not moved far enough yet).
        return known
    }

    private fun setAnchor(lat: Double, lon: Double) {
        anchorLat = lat
        anchorLon = lon
        hasAnchor = true
    }

    fun reset() {
        last = null
        hasAnchor = false
        hasSpeedRef = false
        derivedKmh = 0f
        lastElapsedMs = 0L
    }

    private companion object {
        const val MAX_GAP_SEC = 5f
        const val MAX_PLAUSIBLE_KMH = 300f
        /** Pulling away shows almost at once; slowing down is smoothed. */
        const val SPEED_RISE = 0.85f
        const val SPEED_FALL = 0.6f
        const val STOPPED_KMH = 2f
        /** Movement between two readings below this is GPS noise, not driving. */
        const val JITTER_M = 1.5f
        /** Minimum time span for speed from positions (fast chips send several readings a second). */
        const val SPEED_WINDOW_SEC = 0.9f
        /** With the chip reporting 0 km/h, movement must exceed this share of the accuracy. */
        const val CHIP_ZERO_SHARE = 0.5f
        /** …but never more than this per window, or a poor fix would hide real driving (~15 km/h). */
        const val CHIP_ZERO_MAX_M = 4f
        const val CHIP_BEARING_MIN_KMH = 6f
        const val HEADING_MIN_MOVE_M = 7f
        const val HEADING_MAX_MOVE_M = 15f
        const val ACCURACY_SHARE = 0.6f
        const val STOPPED_FACTOR = 1.5f
    }
}
