package pk.pakmap.feature.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pk.pakmap.feature.map.CarSprites.View

class CarSizeTest {

    private val density = 1f // 160 dpi head unit

    @Test
    fun `unmeasurable scale never crashes and gives the reference size`() {
        // Regression: before layout the scale is NaN, which crashed the app on start.
        for (ppm in listOf(Double.NaN, 0.0, -1.0, Double.POSITIVE_INFINITY)) {
            assertEquals("ppm=$ppm", 40, CarSprites.widthPx(View.TOP, ppm, density))
        }
    }

    @Test
    fun `car grows when zooming in and shrinks when zooming out`() {
        val street = CarSprites.widthPx(View.TOP, 0.63, density)  // 2D follow view
        val closer = CarSprites.widthPx(View.TOP, 2.52, density)  // two zoom levels in
        val farther = CarSprites.widthPx(View.TOP, 0.16, density) // two zoom levels out
        assertEquals(40, street)
        assertTrue("$farther < $street < $closer", farther < street && street < closer)
        assertEquals(80, closer) // 4x scale -> 2x size: grows, but gently
    }

    @Test
    fun `size is bounded at extreme zooms`() {
        assertEquals(110, CarSprites.widthPx(View.TOP, 100.0, density)) // 44 dp body
        assertEquals(28, CarSprites.widthPx(View.TOP, 0.001, density))  // 11 dp body
    }

    @Test
    fun `sizes scale with screen density`() {
        assertEquals(80, CarSprites.widthPx(View.TOP, 1.26, 2f))
    }

    @Test
    fun `3D rear view is drawn larger than the flat top view's body`() {
        // 3D follow view measures ~1 px/m: body 16*1.4*sqrt(1/0.63) ≈ 28 dp -> sprite ≈ 33 px.
        assertEquals(33, CarSprites.widthPx(View.REAR, 1.0, density))
    }
}
