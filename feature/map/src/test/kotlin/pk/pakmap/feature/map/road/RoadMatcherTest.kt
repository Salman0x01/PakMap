package pk.pakmap.feature.map.road

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pk.pakmap.feature.map.road.RoadMatcher.Candidate

class RoadMatcherTest {

    private val lat = 31.5546
    private val lon = 74.3272
    private val m = 1.0 / 111_000.0 // ~1 m in degrees

    /** North-south road [offsetM] metres east of the car. */
    private fun northSouth(info: RoadInfo, offsetM: Double) = Candidate(
        info,
        doubleArrayOf(lat - 200 * m, lat + 200 * m),
        doubleArrayOf(lon + offsetM * m * 1.17, lon + offsetM * m * 1.17),
    )

    /** East-west road [offsetM] metres north of the car. */
    private fun eastWest(info: RoadInfo, offsetM: Double) = Candidate(
        info,
        doubleArrayOf(lat + offsetM * m, lat + offsetM * m),
        doubleArrayOf(lon - 200 * m, lon + 200 * m),
    )

    private val mall = RoadInfo("Mall Road", null, RoadClass.PRIMARY, null)
    private val lane = RoadInfo("Side Lane", null, RoadClass.RESIDENTIAL, null)

    @Test
    fun `picks the closest road`() {
        val r = RoadMatcher.match(lat, lon, null, listOf(northSouth(mall, 5.0), northSouth(lane, 20.0)))
        assertEquals(mall, r)
    }

    @Test
    fun `ignores roads that are too far`() {
        assertNull(RoadMatcher.match(lat, lon, null, listOf(northSouth(mall, 60.0))))
    }

    @Test
    fun `prefers road matching driving direction at a junction`() {
        // Driving north: the east-west cross street is closer but goes the wrong way.
        val r = RoadMatcher.match(lat, lon, 0f, listOf(eastWest(lane, 4.0), northSouth(mall, 10.0)))
        assertEquals(mall, r)
    }

    @Test
    fun `direction works both ways on two-way roads`() {
        val r = RoadMatcher.match(lat, lon, 180f, listOf(northSouth(mall, 3.0)))
        assertEquals(mall, r)
    }

    @Test
    fun `sticks to previous road when nearly tied`() {
        val r = RoadMatcher.match(lat, lon, 0f, listOf(northSouth(lane, 6.0), northSouth(mall, 10.0)), previous = mall)
        assertEquals(mall, r)
    }

    /** North-south one-way carriageway [offsetM] east of the car; [northbound] = vertex order. */
    private fun carriageway(info: RoadInfo, offsetM: Double, northbound: Boolean) = Candidate(
        info,
        doubleArrayOf(lat - 200 * m, lat + 200 * m),
        doubleArrayOf(lon + offsetM * m * 1.17, lon + offsetM * m * 1.17),
        oneway = if (northbound) 1 else -1,
    )

    @Test
    fun `dual carriageway picks your side even when GPS is nearer the other one`() {
        // Driving north; GPS drifted toward the southbound carriageway (closer by 6 m).
        val north = RoadInfo("Warsak Road", null, RoadClass.PRIMARY, null)
        val south = RoadInfo("Warsak Road", "S", RoadClass.PRIMARY, null)
        val r = RoadMatcher.match(lat, lon, 2f, listOf(carriageway(south, 4.0, false), carriageway(north, 10.0, true)))
        assertEquals(north, r)
    }

    @Test
    fun `main road beats a parallel service lane it was already on`() {
        val service = RoadInfo(null, null, RoadClass.SERVICE, null)
        // Service lane 3 m closer, but we were on Mall Road a moment ago.
        val r = RoadMatcher.match(lat, lon, 0f, listOf(northSouth(service, 5.0), northSouth(mall, 8.0)), previous = mall)
        assertEquals(mall, r)
    }
}
