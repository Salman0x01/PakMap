package pk.pakmap.core.location

import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Offline sunrise/sunset (NOAA approximation, accurate to a few minutes) — used to switch the
 * map to night colours automatically.
 */
object SunTimes {

    private const val DAY_MS = 86_400_000L
    private const val J2000 = 2451545.0
    private const val ZENITH_DEG = 90.833 // official sunrise/sunset incl. refraction

    /** True if the sun is down at [timeMs] (UTC millis) at the given position. */
    fun isNight(lat: Double, lon: Double, timeMs: Long): Boolean {
        val (rise, set) = sunriseSunset(lat, lon, timeMs) ?: return polarNight(lat, timeMs)
        return timeMs < rise || timeMs > set
    }

    /**
     * Sunrise and sunset (UTC millis) for the UTC day containing [timeMs],
     * or null during polar day/night (never in Pakistan).
     */
    fun sunriseSunset(lat: Double, lon: Double, timeMs: Long): Pair<Long, Long>? {
        val dayStart = Math.floorDiv(timeMs, DAY_MS) * DAY_MS
        val julianDay = dayStart / DAY_MS.toDouble() + 2440587.5 // midnight = .5
        // Whole days since J2000 (which is a noon epoch): rounding up lands on this day's noon.
        val n = kotlin.math.ceil(julianDay - J2000 + 0.0008)

        val meanSolarNoon = n - lon / 360.0
        val m = Math.toRadians((357.5291 + 0.98560028 * meanSolarNoon) % 360)
        val c = 1.9148 * sin(m) + 0.02 * sin(2 * m) + 0.0003 * sin(3 * m)
        val lambda = Math.toRadians((Math.toDegrees(m) + c + 180 + 102.9372) % 360)
        val transit = J2000 + meanSolarNoon + 0.0053 * sin(m) - 0.0069 * sin(2 * lambda)
        val decl = asin(sin(lambda) * sin(Math.toRadians(23.4397)))

        val latR = Math.toRadians(lat)
        val cosH = (cos(Math.toRadians(ZENITH_DEG)) - sin(latR) * sin(decl)) / (cos(latR) * cos(decl))
        if (cosH < -1 || cosH > 1) return null
        val h = Math.toDegrees(acos(cosH)) / 360.0

        fun toMs(jd: Double) = ((jd - 2440587.5) * DAY_MS).toLong()
        return toMs(transit - h) to toMs(transit + h)
    }

    private fun polarNight(lat: Double, timeMs: Long): Boolean {
        // Fallback only: sun's declination sign vs hemisphere.
        val dayOfYear = ((timeMs / DAY_MS) % 365).toDouble()
        val decl = 23.44 * sin(Math.toRadians(360.0 / 365 * (dayOfYear - 81)))
        return tan(Math.toRadians(lat)) * tan(Math.toRadians(decl)) < 0
    }
}
