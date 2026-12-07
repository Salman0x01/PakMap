package pk.pakmap.feature.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import pk.pakmap.core.location.Fix
import pk.pakmap.core.location.Geo
import pk.pakmap.feature.map.road.RoadClass
import pk.pakmap.feature.map.road.RoadInfo
import pk.pakmap.feature.map.road.RoadMatcher
import pk.pakmap.feature.map.road.RoadSnapper

class RoadSnapperTest {

    private val lat0 = 34.0
    private val lon0 = 71.5
    private val mPerDegLon = 111_320.0 * Math.cos(Math.toRadians(lat0))

    /** A straight north-south road (like Peshawar Ring Road in the test drive photo). */
    private val road = RoadMatcher.Match(
        RoadInfo("Peshawar Ring Road", null, RoadClass.TRUNK, null),
        doubleArrayOf(lat0 - 0.01, lat0 + 0.01),
        doubleArrayOf(lon0, lon0),
    )

    private fun fixEastOfRoad(m: Double, heading: Float?) =
        Fix(lat0, lon0 + m / mPerDegLon, 0L, 10f, 60f, heading)

    @Test
    fun `car drawn beside the road is moved onto it`() {
        val snapped = RoadSnapper.snap(fixEastOfRoad(30.0, 3f), road)
        assertEquals(0.0, Geo.distanceM(snapped.lat, snapped.lon, lat0, lon0), 0.5)
        assertEquals(0f, snapped.headingDeg!!, 0.01f) // aligned with the road, going north
    }

    @Test
    fun `aligns to the road in the direction of travel`() {
        val snapped = RoadSnapper.snap(fixEastOfRoad(10.0, 175f), road)
        assertEquals(180f, snapped.headingDeg!!, 0.01f)
    }

    @Test
    fun `turning off the road is not pulled back onto it`() {
        val fix = fixEastOfRoad(12.0, 90f) // heading east, away from the road
        assertSame(fix, RoadSnapper.snap(fix, road))
    }

    @Test
    fun `far from any matched road the GPS position is kept`() {
        val fix = fixEastOfRoad(60.0, 0f)
        assertSame(fix, RoadSnapper.snap(fix, road))
    }

    @Test
    fun `car stopped right next to the road is drawn on it`() {
        val fix = fixEastOfRoad(6.0, null).copy(speedKmh = 0f)
        val snapped = RoadSnapper.snap(fix, road)
        assertEquals(0.0, Geo.distanceM(snapped.lat, snapped.lon, lat0, lon0), 0.5)
    }

    @Test
    fun `car parked in a fuel station forecourt stays where it is`() {
        // Test drive: parked 25 m off Warsak Road inside a petrol pump, it was pulled onto a street.
        val fix = fixEastOfRoad(25.0, 30f).copy(speedKmh = 0f)
        assertSame(fix, RoadSnapper.snap(fix, road))
    }

    @Test
    fun `while navigating the car is drawn on the route`() {
        val fix = fixEastOfRoad(18.0, 2f)
        val snapped = RoadSnapper.snapTo(fix, road.lats, road.lons, 30.0)
        assertEquals(0.0, Geo.distanceM(snapped.lat, snapped.lon, lat0, lon0), 0.5)
    }
}
