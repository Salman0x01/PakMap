package pk.pakmap.nav

import pk.pakmap.feature.navigation.RoadNameResolver

/** Used when no offline map is installed (online map only): turns are announced without road names. */
object NoRoadNames : RoadNameResolver {
    override fun resolve(queries: List<RoadNameResolver.Query>, callback: (List<String?>) -> Unit) =
        callback(queries.map { null })
}
