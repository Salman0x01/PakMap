package pk.pakmap.feature.map.road

/**
 * Speed limits for cars in Pakistan (km/h).
 * Used when OSM has no `maxspeed` tag for the road — which is most roads today.
 * Values follow NHMP motorway / national-highway limits and typical urban limits;
 * they are estimates and shown as such on screen.
 */
object SpeedLimits {

    fun defaultFor(roadClass: RoadClass): Int = when (roadClass) {
        RoadClass.MOTORWAY -> 120
        RoadClass.TRUNK -> 80
        RoadClass.MOTORWAY_LINK, RoadClass.TRUNK_LINK -> 60
        RoadClass.PRIMARY -> 70
        RoadClass.SECONDARY -> 60
        RoadClass.TERTIARY, RoadClass.UNCLASSIFIED -> 50
        RoadClass.RESIDENTIAL -> 40
        RoadClass.SERVICE -> 30
        RoadClass.LIVING_STREET -> 20
    }

    /**
     * Parses an OSM `maxspeed` value: "80", "80 km/h", "50 mph", "PK:urban".
     * Returns km/h or null if not understood.
     */
    fun parseMaxspeed(raw: String?): Int? {
        val v = raw?.trim()?.lowercase() ?: return null
        ZONE_DEFAULTS[v]?.let { return it }
        val number = NUMBER.find(v)?.value?.toIntOrNull() ?: return null
        val kmh = if ("mph" in v) Math.round(number * 1.609f) else number
        return kmh.takeIf { it in 5..160 }
    }

    private val NUMBER = Regex("""\d+""")

    private val ZONE_DEFAULTS = mapOf(
        "pk:urban" to 50,
        "pk:rural" to 80,
        "pk:motorway" to 120,
        "pk:trunk" to 100,
    )
}
