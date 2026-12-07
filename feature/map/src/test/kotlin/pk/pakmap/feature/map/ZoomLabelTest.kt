package pk.pakmap.feature.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class ZoomLabelTest {

    @Test
    fun `whole steps read as plain multiples`() {
        assertEquals("1×", ZoomLabel.factor(1.0))
        assertEquals("2×", ZoomLabel.factor(2.0))
        assertEquals("8×", ZoomLabel.factor(2.0.pow(3)))
        assertEquals("0.5×", ZoomLabel.factor(0.5))
        assertEquals("0.25×", ZoomLabel.factor(0.25))
    }

    @Test
    fun `pinch steps keep two decimals at most`() {
        assertEquals("1.41×", ZoomLabel.factor(2.0.pow(0.5)))
        assertEquals("0.02×", ZoomLabel.factor(2.0.pow(-6)))
    }

    @Test
    fun `automatic zoom is recognised despite rounding`() {
        assertTrue(ZoomLabel.isOne(1.001))
        assertFalse(ZoomLabel.isOne(1.1))
    }
}
