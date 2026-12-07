package pk.pakmap.feature.map.road

import pk.pakmap.core.location.Fix
import pk.pakmap.core.location.Geo
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot

/**
 * Puts the drawn car on the road it is driving on. Head-unit GPS is often 10–40 m off
 * (antenna behind the dashboard, flyovers, buildings), which drew the car beside the road.
 *
 * The raw fix is projected onto the matched road ([RoadMatcher.Match]) when it is close and
 * the car points along the road. When turning off (heading disagrees) or far from it, the raw
 * position is used, so the car never sticks to a road it has left. Only the *display* uses
 * this: trips, routing and speed keep the real GPS position.
 */
object RoadSnapper {

    /** Further than this from the road centre line, trust the GPS (the car may be off-road). */
    const val MAX_SNAP_M = 40.0
    /** Below this speed the car may be parked off the road: snap only within [MAX_SNAP_SLOW_M]. */
    const val SLOW_KMH = 12f
    const val MAX_SNAP_SLOW_M = 10.0
    /** Car heading must be within this of the road direction (either way) to snap. */
    private const val MAX_ANGLE_DEG = 35f

    private const val M_PER_DEG_LAT = 110_574.0
    private const val M_PER_DEG_LON_EQUATOR = 111_320.0

    fun snap(fix: Fix, road: RoadMatcher.Match?): Fix =
        if (road == null) fix else snapTo(fix, road.lats, road.lons, MAX_SNAP_M)

    /**
     * Snaps onto a polyline (a road, or the active route), or returns [fix] unchanged when the
     * car is further than [maxM] from it or not pointing along it.
     */
    fun snapTo(fix: Fix, lats: DoubleArray, lons: DoubleArray, maxM: Double): Fix {
        if (lats.size < 2) return fix
        val mPerDegLon = M_PER_DEG_LON_EQUATOR * cos(Math.toRadians(fix.lat))

        var bestDist = Double.MAX_VALUE
        var bestX = 0.0
        var bestY = 0.0
        var bestBearing = 0f
        for (i in 0 until lats.size - 1) {
            val ax = (lons[i] - fix.lon) * mPerDegLon
            val ay = (lats[i] - fix.lat) * M_PER_DEG_LAT
            val bx = (lons[i + 1] - fix.lon) * mPerDegLon
            val by = (lats[i + 1] - fix.lat) * M_PER_DEG_LAT
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy
            if (len2 == 0.0) continue
            val t = ((-ax * dx - ay * dy) / len2).coerceIn(0.0, 1.0)
            val px = ax + t * dx
            val py = ay + t * dy
            val d = hypot(px, py)
            if (d < bestDist) {
                bestDist = d
                bestX = px
                bestY = py
                bestBearing = Geo.normalize(Math.toDegrees(atan2(dx, dy)).toFloat())
            }
        }
        // Moving slowly or parked (fuel station forecourt, car park, gali) the car may really be
        // off the road: only snap when the GPS is already very close to it.
        val limitM = if (fix.speedKmh < SLOW_KMH) minOf(maxM, MAX_SNAP_SLOW_M) else maxM
        if (bestDist > limitM) return fix

        // Align with the road in the direction the car is going (roads run both ways).
        var heading = fix.headingDeg
        if (heading != null) {
            val forward = Geo.headingDelta(bestBearing, heading)
            val backward = Geo.headingDelta(bestBearing + 180f, heading)
            if (minOf(forward, backward) > MAX_ANGLE_DEG) return fix // turning off this road
            heading = if (forward <= backward) bestBearing else Geo.normalize(bestBearing + 180f)
        }
        return fix.copy(
            lat = fix.lat + bestY / M_PER_DEG_LAT,
            lon = fix.lon + bestX / mPerDegLon,
            headingDeg = heading,
        )
    }
}
