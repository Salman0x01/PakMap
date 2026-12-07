package pk.pakmap.feature.search

import pk.pakmap.core.location.LatLon

/** A search result. */
data class Place(
    val name: String,
    /** city | town | village | suburb | hamlet | locality | road | poi | coordinates */
    val kind: String,
    /** e.g. "hospital", "fuel", "primary" */
    val category: String?,
    /** Nearest town/city name, e.g. "Lahore". */
    val area: String?,
    val position: LatLon,
    /** Importance from the index (cities high, small POIs low). */
    val rank: Int,
) {
    /** Second line in result lists: "Hospital · Lahore". */
    val subtitle: String
        get() = listOfNotNull(
            category?.takeIf { it != kind || kind !in setOf("road", "poi") }?.let(::prettyCategory),
            area?.takeIf { it != name },
        ).distinct().joinToString(" · ")

    private fun prettyCategory(c: String): String = when (kind) {
        "road" -> "Road"
        else -> c.replace('_', ' ').replaceFirstChar(Char::uppercase)
    }
}
