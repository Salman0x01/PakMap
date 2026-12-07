package pk.pakmap.feature.navigation

import pk.pakmap.core.location.Geo
import pk.pakmap.core.location.LatLon

/** What the driver has to do at a point on the route. */
enum class ManeuverType {
    STRAIGHT, TURN_LEFT, TURN_SLIGHT_LEFT, TURN_SHARP_LEFT,
    TURN_RIGHT, TURN_SLIGHT_RIGHT, TURN_SHARP_RIGHT,
    KEEP_LEFT, KEEP_RIGHT, EXIT_LEFT, EXIT_RIGHT,
    U_TURN, ROUNDABOUT, ARRIVE;

    companion object {
        /** BRouter JSON command index → maneuver (see BRouter VoiceHint.getJsonCommandIndex). */
        fun fromBRouter(code: Int): ManeuverType? = when (code) {
            1 -> STRAIGHT
            2 -> TURN_LEFT
            3 -> TURN_SLIGHT_LEFT
            4 -> TURN_SHARP_LEFT
            5 -> TURN_RIGHT
            6 -> TURN_SLIGHT_RIGHT
            7 -> TURN_SHARP_RIGHT
            8 -> KEEP_LEFT
            9 -> KEEP_RIGHT
            10, 11, 15 -> U_TURN
            13, 14 -> ROUNDABOUT
            17 -> EXIT_LEFT
            18 -> EXIT_RIGHT
            else -> null // 12 off-route, 16 beeline: not driving instructions
        }
    }
}

/**
 * @property index point index on the route where the maneuver happens
 * @property exit roundabout exit number (1-based), 0 if not a roundabout
 * @property roadName road you turn onto, filled in after routing (null if unknown)
 */
data class Maneuver(
    val index: Int,
    val type: ManeuverType,
    val exit: Int = 0,
    val roadName: String? = null,
)

/**
 * A calculated route: polyline with cumulative distance/time per point, plus maneuvers.
 * Immutable; a re-route produces a new Route.
 */
class Route(
    val lats: DoubleArray,
    val lons: DoubleArray,
    /** Cumulative distance from the start to each point, metres. */
    val cumDistM: DoubleArray,
    /** Cumulative driving time from the start to each point, seconds. */
    val cumTimeS: DoubleArray,
    val maneuvers: List<Maneuver>,
) {
    init {
        require(lats.size >= 2 && lats.size == lons.size && lats.size == cumDistM.size && lats.size == cumTimeS.size)
    }

    val size: Int get() = lats.size
    val totalDistanceM: Double get() = cumDistM.last()
    val totalTimeS: Double get() = cumTimeS.last()
    val start: LatLon get() = LatLon(lats.first(), lons.first())
    val end: LatLon get() = LatLon(lats.last(), lons.last())

    fun point(i: Int) = LatLon(lats[i], lons[i])

    fun withManeuvers(list: List<Maneuver>) = Route(lats, lons, cumDistM, cumTimeS, list)

    companion object {
        /** Assumed speed when the router gives no timing (urban average). */
        private const val FALLBACK_SPEED_MPS = 40.0 / 3.6

        fun of(points: List<LatLon>, timesS: DoubleArray?, maneuvers: List<Maneuver>): Route {
            val n = points.size
            val lats = DoubleArray(n) { points[it].lat }
            val lons = DoubleArray(n) { points[it].lon }
            val dist = DoubleArray(n)
            for (i in 1 until n) dist[i] = dist[i - 1] + Geo.distanceM(lats[i - 1], lons[i - 1], lats[i], lons[i])
            val times = if (timesS != null && timesS.size == n) timesS else DoubleArray(n) { dist[it] / FALLBACK_SPEED_MPS }
            return Route(lats, lons, dist, times, maneuvers)
        }
    }
}
