package pk.pakmap.core.location

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Small, allocation-free geodesy helpers (accurate enough for driving). */
object Geo {
    private const val EARTH_RADIUS_M = 6_371_008.8

    fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = (lat2 - lat1).toRad()
        val dLon = (lon2 - lon1).toRad()
        val a = sin(dLat / 2).let { it * it } +
            cos(lat1.toRad()) * cos(lat2.toRad()) * sin(dLon / 2).let { it * it }
        return 2 * EARTH_RADIUS_M * asin(sqrt(a))
    }

    /** Initial bearing from point 1 to point 2, degrees 0..360. */
    fun bearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val p1 = lat1.toRad()
        val p2 = lat2.toRad()
        val dLon = (lon2 - lon1).toRad()
        val y = sin(dLon) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dLon)
        return normalize(Math.toDegrees(atan2(y, x)).toFloat())
    }

    /** Smallest absolute difference between two headings, 0..180. */
    fun headingDelta(a: Float, b: Float): Float {
        val d = abs(normalize(a) - normalize(b))
        return if (d > 180f) 360f - d else d
    }

    fun normalize(deg: Float): Float = ((deg % 360f) + 360f) % 360f

    private fun Double.toRad() = this * PI / 180.0
}
