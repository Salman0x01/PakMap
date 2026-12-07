package pk.pakmap.feature.map

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Geometry of the game-style arrow painted on the road at the next turn: a shaft following the
 * route from [BEFORE_M] before the turn to [AFTER_M] after it, and a chevron head at its tip
 * pointing the way out of the turn. Pure maths (unit-tested); [RouteOverlay] draws it.
 */
internal object TurnArrow {

    class Shape(
        val shaftLats: DoubleArray,
        val shaftLons: DoubleArray,
        /** Three points: left barb end, tip, right barb end. */
        val headLats: DoubleArray,
        val headLons: DoubleArray,
    )

    const val BEFORE_M = 30.0
    const val AFTER_M = 15.0
    private const val HEAD_LEN_M = 9.0
    private const val HEAD_ANGLE_DEG = 38.0
    private const val M_PER_DEG_LAT = 110_574.0
    private const val M_PER_DEG_LON_EQUATOR = 111_320.0

    /** Arrow for the turn at route point [index], or null if the route is too short there. */
    fun shape(lats: DoubleArray, lons: DoubleArray, index: Int): Shape? {
        if (lats.size < 2 || index !in lats.indices) return null
        val back = walk(lats, lons, index, -1, BEFORE_M)
        val ahead = walk(lats, lons, index, +1, AFTER_M)
        val pts = back.asReversed() + listOf(lats[index] to lons[index]) + ahead
        if (pts.size < 2) return null

        // Head direction: from a point a few metres before the tip to the tip.
        val tip = pts.last()
        val base = pts[pts.size - 2]
        val kx = M_PER_DEG_LON_EQUATOR * cos(Math.toRadians(tip.first))
        val dx = (tip.second - base.second) * kx
        val dy = (tip.first - base.first) * M_PER_DEG_LAT
        if (hypot(dx, dy) < 0.01) return null
        val dir = atan2(dy, dx)
        fun barb(sign: Int): Pair<Double, Double> {
            val a = dir + Math.PI - sign * Math.toRadians(HEAD_ANGLE_DEG)
            return (tip.first + HEAD_LEN_M * sin(a) / M_PER_DEG_LAT) to (tip.second + HEAD_LEN_M * cos(a) / kx)
        }
        val left = barb(+1)
        val right = barb(-1)
        return Shape(
            DoubleArray(pts.size) { pts[it].first },
            DoubleArray(pts.size) { pts[it].second },
            doubleArrayOf(left.first, tip.first, right.first),
            doubleArrayOf(left.second, tip.second, right.second),
        )
    }

    /** Points along the route from [index] in [step] direction, cut exactly at [lengthM]. */
    private fun walk(lats: DoubleArray, lons: DoubleArray, index: Int, step: Int, lengthM: Double): List<Pair<Double, Double>> {
        val out = ArrayList<Pair<Double, Double>>()
        var left = lengthM
        var i = index
        while (left > 0 && i + step in lats.indices) {
            val j = i + step
            val kx = M_PER_DEG_LON_EQUATOR * cos(Math.toRadians(lats[i]))
            val seg = hypot((lons[j] - lons[i]) * kx, (lats[j] - lats[i]) * M_PER_DEG_LAT)
            if (seg >= left) {
                val t = left / seg
                out += (lats[i] + (lats[j] - lats[i]) * t) to (lons[i] + (lons[j] - lons[i]) * t)
                return out
            }
            out += lats[j] to lons[j]
            left -= seg
            i = j
        }
        return out
    }
}
