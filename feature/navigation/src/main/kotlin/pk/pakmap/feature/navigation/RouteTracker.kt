package pk.pakmap.feature.navigation

import pk.pakmap.core.location.Fix
import pk.pakmap.core.location.Geo
import kotlin.math.cos
import kotlin.math.hypot

/**
 * Follows the car along a [Route]: where it is on the route, what's left, the next maneuver,
 * and whether it has left the route (→ re-route) or arrived. Pure logic, unit-tested.
 */
class RouteTracker(route: Route) {

    var route: Route = route
        private set

    /** Swaps in the same route with updated maneuvers (e.g. road names), keeping progress. */
    fun updateManeuvers(named: Route) {
        require(named.size == route.size) { "Geometry changed; create a new tracker" }
        route = named
    }

    data class Progress(
        /** Index of the route segment (point i → i+1) the car is on. */
        val segment: Int,
        val snappedLat: Double,
        val snappedLon: Double,
        val distanceFromRouteM: Double,
        val travelledM: Double,
        val remainingM: Double,
        val remainingS: Double,
        val nextManeuver: Maneuver?,
        val distanceToManeuverM: Double,
        /** Maneuver after the next one, if it comes soon after (for "then turn left"). */
        val thenManeuver: Maneuver?,
        val offRoute: Boolean,
        val arrived: Boolean,
    )

    private var segment = 0
    private var offRouteCount = 0
    private var wrongWayCount = 0
    /** When the current off-route / wrong-way streak began (fix time). */
    private var offRouteSince = 0L
    private var wrongWaySince = 0L

    fun update(fix: Fix): Progress {
        val best = findSegment(fix)
        segment = best.segment

        val tolerance = maxOf(OFF_ROUTE_MIN_M, fix.accuracyM * 1.5)
        offRouteCount = if (best.distance > tolerance) offRouteCount + 1 else 0
        if (offRouteCount == 1) offRouteSince = fix.timeMs

        val heading = fix.headingDeg
        val segBearing = Geo.bearingDeg(route.lats[segment], route.lons[segment], route.lats[segment + 1], route.lons[segment + 1])
        val wrongWay = heading != null && fix.speedKmh > WRONG_WAY_MIN_KMH && Geo.headingDelta(heading, segBearing) > WRONG_WAY_DEG
        wrongWayCount = if (wrongWay) wrongWayCount + 1 else 0
        if (wrongWayCount == 1) wrongWaySince = fix.timeMs

        val segLen = route.cumDistM[segment + 1] - route.cumDistM[segment]
        val travelled = route.cumDistM[segment] + segLen * best.t
        val remaining = (route.totalDistanceM - travelled).coerceAtLeast(0.0)
        val timeAt = route.cumTimeS[segment] + (route.cumTimeS[segment + 1] - route.cumTimeS[segment]) * best.t
        val remainingS = (route.totalTimeS - timeAt).coerceAtLeast(0.0)

        val next = route.maneuvers.firstOrNull { it.index > segment || (it.index == segment && best.t < 0.01) }
        val toNext = next?.let { (route.cumDistM[it.index] - travelled).coerceAtLeast(0.0) } ?: remaining
        val then = next?.let { n ->
            route.maneuvers.firstOrNull { it.index > n.index }
                ?.takeIf { route.cumDistM[it.index] - route.cumDistM[n.index] < THEN_WITHIN_M }
        }

        val arrived = remaining < ARRIVE_M && best.distance < ARRIVE_M * 2

        return Progress(
            segment = segment,
            snappedLat = best.lat,
            snappedLon = best.lon,
            distanceFromRouteM = best.distance,
            travelledM = travelled,
            remainingM = remaining,
            remainingS = remainingS,
            nextManeuver = next,
            distanceToManeuverM = toNext,
            thenManeuver = then,
            // Several readings AND a minimum time: the GPS may send many readings a second, and a
            // brief GPS jump or a lane change must not trigger "Recalculating".
            offRoute = !arrived && (
                (offRouteCount >= OFF_ROUTE_FIXES && fix.timeMs - offRouteSince >= OFF_ROUTE_MIN_MS) ||
                    (wrongWayCount >= WRONG_WAY_FIXES && fix.timeMs - wrongWaySince >= WRONG_WAY_MIN_MS)
                ),
            arrived = arrived,
        )
    }

    private class Snap(val segment: Int, val t: Double, val lat: Double, val lon: Double, val distance: Double)

    /**
     * Searches near the last known segment first (so a route that loops back past itself
     * doesn't make the car jump ahead); falls back to the whole route if nothing is close.
     */
    private fun findSegment(fix: Fix): Snap {
        val local = search(fix, (segment - LOOK_BEHIND).coerceAtLeast(0), (segment + LOOK_AHEAD).coerceAtMost(route.size - 2))
        if (local.distance <= LOCAL_MATCH_M) return local
        val global = search(fix, 0, route.size - 2)
        return if (global.distance < local.distance) global else local
    }

    private fun search(fix: Fix, from: Int, to: Int): Snap {
        val mPerDegLat = 110_574.0
        val mPerDegLon = 111_320.0 * cos(Math.toRadians(fix.lat))
        var best: Snap? = null
        for (i in from..to) {
            val ax = (route.lons[i] - fix.lon) * mPerDegLon
            val ay = (route.lats[i] - fix.lat) * mPerDegLat
            val bx = (route.lons[i + 1] - fix.lon) * mPerDegLon
            val by = (route.lats[i + 1] - fix.lat) * mPerDegLat
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else ((-ax * dx - ay * dy) / len2).coerceIn(0.0, 1.0)
            val d = hypot(ax + t * dx, ay + t * dy)
            if (best == null || d < best.distance) {
                best = Snap(
                    i, t,
                    route.lats[i] + (route.lats[i + 1] - route.lats[i]) * t,
                    route.lons[i] + (route.lons[i + 1] - route.lons[i]) * t,
                    d,
                )
            }
        }
        return best!!
    }

    private companion object {
        const val OFF_ROUTE_MIN_M = 40.0
        const val OFF_ROUTE_FIXES = 3
        const val OFF_ROUTE_MIN_MS = 2_000L
        const val WRONG_WAY_MIN_MS = 4_000L
        const val WRONG_WAY_DEG = 135f
        const val WRONG_WAY_MIN_KMH = 15f
        const val WRONG_WAY_FIXES = 5
        const val ARRIVE_M = 25.0
        const val THEN_WITHIN_M = 150.0
        const val LOOK_BEHIND = 3
        const val LOOK_AHEAD = 60
        const val LOCAL_MATCH_M = 60.0
    }
}
