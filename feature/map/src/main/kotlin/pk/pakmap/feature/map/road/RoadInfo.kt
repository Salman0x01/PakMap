package pk.pakmap.feature.map.road

/** OSM `highway=*` classes that cars drive on, from biggest to smallest. */
enum class RoadClass(val osmValues: Set<String>) {
    MOTORWAY(setOf("motorway")),
    MOTORWAY_LINK(setOf("motorway_link")),
    TRUNK(setOf("trunk")),
    TRUNK_LINK(setOf("trunk_link")),
    PRIMARY(setOf("primary", "primary_link")),
    SECONDARY(setOf("secondary", "secondary_link")),
    TERTIARY(setOf("tertiary", "tertiary_link")),
    UNCLASSIFIED(setOf("unclassified", "road")),
    RESIDENTIAL(setOf("residential")),
    LIVING_STREET(setOf("living_street")),
    SERVICE(setOf("service"));

    companion object {
        private val byOsm = entries.flatMap { c -> c.osmValues.map { it to c } }.toMap()

        /** null for footways, tracks, etc. — not roads a car should snap to. */
        fun fromOsm(highway: String?): RoadClass? = highway?.let { byOsm[it] }
    }
}

/** The road the car is currently on. */
data class RoadInfo(
    val name: String?,
    val ref: String?,
    val roadClass: RoadClass,
    /** Signed limit from OSM `maxspeed`, if mapped. */
    val taggedLimitKmh: Int?,
) {
    /** What to show on screen: "M-2 · Motorway", "Mall Road", or the class name. */
    val displayName: String
        get() = listOfNotNull(ref, name).distinct().joinToString(" · ").ifEmpty { roadClass.label() }

    val limitKmh: Int get() = taggedLimitKmh ?: SpeedLimits.defaultFor(roadClass)
    val limitIsEstimated: Boolean get() = taggedLimitKmh == null
}

private fun RoadClass.label() = when (this) {
    RoadClass.MOTORWAY -> "Motorway"
    RoadClass.MOTORWAY_LINK -> "Motorway ramp"
    RoadClass.TRUNK -> "National highway"
    RoadClass.TRUNK_LINK -> "Highway ramp"
    RoadClass.PRIMARY -> "Main road"
    RoadClass.SECONDARY -> "Secondary road"
    RoadClass.TERTIARY -> "Local road"
    RoadClass.UNCLASSIFIED -> "Road"
    RoadClass.RESIDENTIAL -> "Residential street"
    RoadClass.LIVING_STREET -> "Street"
    RoadClass.SERVICE -> "Service road"
}
