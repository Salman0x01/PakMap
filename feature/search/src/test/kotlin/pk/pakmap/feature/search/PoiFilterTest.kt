package pk.pakmap.feature.search

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class PoiFilterTest {

    /** The app's place filters and the generated map theme must use the same ids. */
    @Test
    fun `filter ids match the map theme place table`() {
        val ids = File("../map/src/main/assets/themes/place-ids.txt").readText().split(',').map { it.trim() }.toSet()
        assertEquals(ids, PoiFilter.ids)
    }
}
