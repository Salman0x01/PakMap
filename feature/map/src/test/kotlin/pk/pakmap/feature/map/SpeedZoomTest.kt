package pk.pakmap.feature.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedZoomTest {

    @Test
    fun `close when stopped, further out as speed rises`() {
        assertEquals(17.0, SpeedZoom.zoomFor(0f), 1e-9)
        var last = SpeedZoom.zoomFor(0f)
        for (v in 5..150 step 5) {
            val z = SpeedZoom.zoomFor(v.toFloat())
            assertTrue("zoom must never increase with speed ($v km/h)", z <= last + 1e-9)
            last = z
        }
        assertEquals(14.4, SpeedZoom.zoomFor(200f), 1e-9)
    }

    @Test
    fun `smooth, no jumps between nearby speeds`() {
        for (v in 0..140) {
            val dz = SpeedZoom.zoomFor(v.toFloat()) - SpeedZoom.zoomFor(v + 1f)
            assertTrue("jump at $v km/h: $dz", dz < 0.05)
        }
    }

    @Test
    fun `calm zoom ignores speed jitter and steps in quarter levels`() {
        val z = CalmZoom()
        var changes = 0
        // 60 s of city driving jittering 28..36 km/h, one fix a second.
        for (t in 0..60) if (z.update(if (t % 2 == 0) 28f else 36f, t * 1000L)) changes++
        assertTrue("changed $changes times", changes <= 3)
        assertEquals(0.0, (z.zoom * 4) % 1.0, 1e-9) // quarter steps
    }

    @Test
    fun `calm zoom still zooms out on the motorway`() {
        val z = CalmZoom()
        for (t in 0..120) z.update(120f, t * 1000L)
        assertEquals(14.5, z.zoom, 0.13)
    }
}
