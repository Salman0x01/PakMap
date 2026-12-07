package pk.pakmap.feature.map.road

import pk.pakmap.core.location.Geo
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot

/**
 * Picks the road the car is on from nearby map roads.
 * Pure logic — no map library types — so it is unit-tested on the PC.
 */
object RoadMatcher {

    /** A road polyline near the car. [lats]/[lons] are its vertices in order. */
    /**
     * @property oneway 1 = traffic only in vertex order, -1 = only against it, 0 = both ways.
     *   Divided roads are mapped as two one-way carriageways: this is what tells them apart.
     */
    class Candidate(val info: RoadInfo, val lats: DoubleArray, val lons: DoubleArray, val oneway: Int = 0)

    /** The matched road and the shape of the piece the car is on (for snapping the car to it). */
    class Match(val info: RoadInfo, val lats: DoubleArray, val lons: DoubleArray)

    /** Max distance from the road centre line to still count as "on" it. */
    const val MAX_DIST_M = 35.0

    private const val WRONG_DIRECTION_PENALTY_M = 25.0
    private const val STICKY_BONUS_M = 8.0
    /** Same kind of road as before (main road stays a main road at a service-lane fork). */
    private const val SAME_CLASS_BONUS_M = 3.0
    /** Driving against a one-way road: practically never right (the other carriageway is). */
    private const val AGAINST_ONEWAY_PENALTY_M = 60.0
    private const val DIRECTION_TOLERANCE_DEG = 40f
    private const val M_PER_DEG_LAT = 110_574.0
    private const val M_PER_DEG_LON_EQUATOR = 111_320.0

    /**
     * @param headingDeg car heading, or null when unknown (standing still)
     * @param previous road from the last lookup — preferred on ties so the name
     *        doesn't flicker between parallel roads / service lanes.
     */
    fun match(
        lat: Double,
        lon: Double,
        headingDeg: Float?,
        candidates: List<Candidate>,
        previous: RoadInfo? = null,
    ): RoadInfo? = matchShape(lat, lon, headingDeg, candidates, previous)?.info

    /** Like [match], also returning the matched road piece's geometry. */
    fun matchShape(
        lat: Double,
        lon: Double,
        headingDeg: Float?,
        candidates: List<Candidate>,
        previous: RoadInfo? = null,
    ): Match? {
        val mPerDegLon = M_PER_DEG_LON_EQUATOR * cos(Math.toRadians(lat))
        var best: Candidate? = null
        var bestScore = Double.MAX_VALUE

        for (c in candidates) {
            for (i in 0 until c.lats.size - 1) {
                // Local flat projection around the car (metres).
                val ax = (c.lons[i] - lon) * mPerDegLon
                val ay = (c.lats[i] - lat) * M_PER_DEG_LAT
                val bx = (c.lons[i + 1] - lon) * mPerDegLon
                val by = (c.lats[i + 1] - lat) * M_PER_DEG_LAT
                val dist = distanceToSegment(ax, ay, bx, by)
                if (dist > MAX_DIST_M) continue

                var score = dist
                if (headingDeg != null) {
                    val segBearing = Geo.normalize(Math.toDegrees(atan2(bx - ax, by - ay)).toFloat())
                    val forward = Geo.headingDelta(segBearing, headingDeg)
                    val backward = Geo.headingDelta(segBearing + 180f, headingDeg)
                    val delta = when (c.oneway) {
                        1 -> forward
                        -1 -> backward
                        else -> minOf(forward, backward) // two-way: either direction is fine
                    }
                    if (c.oneway != 0 && delta > 90f) score += AGAINST_ONEWAY_PENALTY_M
                    else if (delta > DIRECTION_TOLERANCE_DEG) score += WRONG_DIRECTION_PENALTY_M
                }
                if (previous != null) {
                    if (c.info == previous) score -= STICKY_BONUS_M
                    else if (c.info.roadClass == previous.roadClass) score -= SAME_CLASS_BONUS_M
                }

                if (score < bestScore) {
                    bestScore = score
                    best = c
                }
            }
        }
        return best?.let { Match(it.info, it.lats, it.lons) }
    }

    /** Distance from the origin (the car) to segment A-B. */
    private fun distanceToSegment(ax: Double, ay: Double, bx: Double, by: Double): Double {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0.0) 0.0 else ((-ax * dx - ay * dy) / len2).coerceIn(0.0, 1.0)
        return hypot(ax + t * dx, ay + t * dy)
    }
}
