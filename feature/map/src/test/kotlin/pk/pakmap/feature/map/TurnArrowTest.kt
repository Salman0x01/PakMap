package pk.pakmap.feature.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pk.pakmap.core.location.Geo

class TurnArrowTest {

    private val lat0 = 34.0
    private val lon0 = 71.5
    private val kx = 111_320.0 * Math.cos(Math.toRadians(lat0))

    /** Route going north 100 m, then turning right (east) for 100 m; turn at index 10. */
    private val lats = DoubleArray(21) { i -> lat0 + (minOf(i, 10) * 10.0) / 110_574.0 }
    private val lons = DoubleArray(21) { i -> lon0 + (maxOf(i - 10, 0) * 10.0) / kx }

    @Test
    fun `shaft runs 30 m before the turn to 15 m after it`() {
        val s = TurnArrow.shape(lats, lons, 10)!!
        val start = Geo.distanceM(s.shaftLats.first(), s.shaftLons.first(), lats[10], lons[10])
        val end = Geo.distanceM(s.shaftLats.last(), s.shaftLons.last(), lats[10], lons[10])
        assertEquals(30.0, start, 0.5)
        assertEquals(15.0, end, 0.5)
    }

    @Test
    fun `head points the way out of the turn`() {
        val s = TurnArrow.shape(lats, lons, 10)!!
        // Tip is the shaft end; both barbs lie behind it (west of it, since we exit eastwards).
        assertEquals(s.shaftLons.last(), s.headLons[1], 1e-9)
        assertTrue(s.headLons[0] < s.headLons[1] && s.headLons[2] < s.headLons[1])
        assertTrue("barbs on both sides", (s.headLats[0] - s.headLats[1]) * (s.headLats[2] - s.headLats[1]) < 0)
    }

    @Test
    fun `turn near the route start or end is clipped, not crashing`() {
        assertNotNull(TurnArrow.shape(lats, lons, 1))
        assertNotNull(TurnArrow.shape(lats, lons, 20))
        assertNull(TurnArrow.shape(lats, lons, 99))
    }
}
