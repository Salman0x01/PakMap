package pk.pakmap.feature.navigation

import org.json.JSONObject
import pk.pakmap.core.location.LatLon

/**
 * Parses BRouter's GeoJSON output (the same format brouter-web uses):
 * geometry = LineString of [lon, lat(, ele)], properties.times = cumulative seconds per point,
 * properties.voicehints = [[pointIndex, command, exitNumber, distanceToNext, angle], ...].
 */
object BRouterJson {

    fun parse(json: String): Route {
        val feature = JSONObject(json).getJSONArray("features").getJSONObject(0)
        val props = feature.getJSONObject("properties")

        val coords = feature.getJSONObject("geometry").getJSONArray("coordinates")
        val points = ArrayList<LatLon>(coords.length())
        for (i in 0 until coords.length()) {
            val c = coords.getJSONArray(i)
            points += LatLon(lat = c.getDouble(1), lon = c.getDouble(0))
        }
        require(points.size >= 2) { "Route has fewer than 2 points" }

        val times = props.optJSONArray("times")?.let { a ->
            DoubleArray(a.length()) { a.getDouble(it) }
        }

        val maneuvers = ArrayList<Maneuver>()
        props.optJSONArray("voicehints")?.let { hints ->
            for (i in 0 until hints.length()) {
                val h = hints.getJSONArray(i)
                val index = h.getInt(0).coerceIn(0, points.size - 1)
                val type = ManeuverType.fromBRouter(h.getInt(1)) ?: continue
                maneuvers += Maneuver(index, type, exit = h.optInt(2, 0))
            }
        }
        maneuvers += Maneuver(points.size - 1, ManeuverType.ARRIVE)

        return Route.of(points, times, maneuvers.sortedBy { it.index })
    }
}
