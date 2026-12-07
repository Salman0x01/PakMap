package pk.pakmap.nav

import pk.pakmap.core.location.Fix
import pk.pakmap.feature.map.road.RoadLookup
import pk.pakmap.feature.navigation.RoadNameResolver

/** Lets navigation name the roads after each turn using the offline map file. */
class MapRoadNames(private val lookup: RoadLookup) : RoadNameResolver {

    override fun resolve(queries: List<RoadNameResolver.Query>, callback: (List<String?>) -> Unit) {
        val points = queries.map { Fix(it.lat, it.lon, 0L, 5f, 30f, it.headingDeg) }
        lookup.lookupBatch(points) { roads ->
            callback(roads.map { road -> road?.let { it.name ?: it.ref } })
        }
    }
}
