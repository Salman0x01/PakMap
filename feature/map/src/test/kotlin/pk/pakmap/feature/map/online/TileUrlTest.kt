package pk.pakmap.feature.map.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TileUrlTest {

    @Test
    fun `template is split into base and VTM path`() {
        val t = TileUrl.parse("https://tiles.openfreemap.org/planet/20261122_124456_pt/{z}/{x}/{y}.pbf")!!
        assertEquals("https://tiles.openfreemap.org/planet/20261122_124456_pt", t.base)
        assertEquals("/{Z}/{X}/{Y}.pbf", t.path)
        assertEquals("https://tiles.openfreemap.org/planet/20261122_124456_pt/{z}/{x}/{y}.pbf", t.template)
    }

    @Test
    fun `only https xyz templates are accepted`() {
        assertNull(TileUrl.parse("http://insecure.example/{z}/{x}/{y}.pbf"))
        assertNull(TileUrl.parse("https://example.org/tiles.pbf"))
        assertNull(TileUrl.parse("https://{z}/{x}/{y}"))
        assertNull(TileUrl.parse(null))
    }

    @Test
    fun `first usable tile url is read from TileJSON`() {
        val json = """{"tilejson":"3.0.0","tiles":["ftp://x/{z}/{x}/{y}","https://h/p/v2/{z}/{x}/{y}.pbf"],"maxzoom":14}"""
        assertEquals(TileUrl("https://h/p/v2", "/{Z}/{X}/{Y}.pbf"), TileUrl.fromTileJson(json))
    }

    @Test
    fun `broken TileJSON gives null`() {
        assertNull(TileUrl.fromTileJson("<html>captive portal</html>"))
        assertNull(TileUrl.fromTileJson("""{"tiles":[]}"""))
    }
}
