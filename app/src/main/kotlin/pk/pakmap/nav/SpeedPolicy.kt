package pk.pakmap.nav

import pk.pakmap.core.settings.DriveSettings
import pk.pakmap.feature.map.road.RoadClass
import pk.pakmap.feature.map.road.RoadInfo

/** Which speed limit applies on a road, given the driver's settings. */
object SpeedPolicy {

    /** Signed limit from the map (if enabled and known), else the driver's default for that road type. */
    fun limitFor(road: RoadInfo, s: DriveSettings): Int {
        if (s.preferMapSpeedLimits) road.taggedLimitKmh?.let { return it }
        val l = s.limits
        return when (road.roadClass) {
            RoadClass.MOTORWAY -> l.motorway
            RoadClass.TRUNK -> l.highway
            RoadClass.MOTORWAY_LINK, RoadClass.TRUNK_LINK -> l.ramp
            RoadClass.PRIMARY -> l.primary
            RoadClass.SECONDARY -> l.secondary
            RoadClass.TERTIARY, RoadClass.UNCLASSIFIED -> l.local
            RoadClass.RESIDENTIAL -> l.residential
            RoadClass.SERVICE -> l.service
            RoadClass.LIVING_STREET -> l.livingStreet
        }
    }

    /** True when the shown limit is a default rather than a signed limit from the map. */
    fun isEstimated(road: RoadInfo, s: DriveSettings) = !(s.preferMapSpeedLimits && road.taggedLimitKmh != null)
}
