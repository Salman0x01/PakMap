package pk.pakmap.feature.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pk.pakmap.core.location.LatLon

class SearchQueryTest {

    @Test
    fun `builds prefix query and strips FTS syntax`() {
        assertEquals("mall* rd*", SearchQuery.toFts("Mall rd"))
        // Quotes/operators are dropped; "OR" becomes a plain lowercase prefix term.
        assertEquals("jinnah* hospital* or*", SearchQuery.toFts("  jinnah \"hospital\" OR* -"))
        assertNull(SearchQuery.toFts(" -* \" "))
    }

    @Test
    fun `name-only query uses FTS column filter`() {
        assertEquals("name:warsak* name:road*", SearchQuery.toFtsNameOnly("Warsak Road"))
    }

    @Test
    fun `parses coordinates`() {
        assertEquals(LatLon(31.5546, 74.3272), SearchQuery.parseCoordinates("31.5546, 74.3272"))
        assertEquals(LatLon(24.86, 67.01), SearchQuery.parseCoordinates("24.86 67.01"))
        assertNull(SearchQuery.parseCoordinates("Mall Road 12"))
        assertNull(SearchQuery.parseCoordinates("95.0, 74.0"))
    }

    @Test
    fun `nearby result beats far one with same name`() {
        val lahore = LatLon(31.55, 74.33)
        val farMall = Place("Mall Road", "road", "trunk", "Rawalpindi", LatLon(33.60, 73.05), 45)
        val nearMall = Place("Mall Road", "road", "primary", "Lahore", LatLon(31.56, 74.32), 35)
        val ranked = SearchQuery.rank("mall road", listOf(farMall, nearMall), lahore)
        assertEquals("Lahore", ranked.first().area)
    }

    @Test
    fun `exact name beats partial`() {
        val a = Place("Liberty Market", "poi", "marketplace", "Lahore", LatLon(31.51, 74.34), 10)
        val b = Place("Liberty", "suburb", "suburb", "Lahore", LatLon(31.51, 74.34), 60)
        assertEquals("Liberty", SearchQuery.rank("liberty", listOf(a, b), null).first().name)
    }

    private val warsak = LatLon(34.06, 71.51)

    @Test
    fun `nearest first, then further away`() {
        val far = Place("Afzal Bakers", "poi", "bakery", "Peshawar", LatLon(34.00, 71.55), 10)
        val near = Place("Afzal Bakers", "poi", "bakery", "Peshawar", LatLon(34.061, 71.511), 10)
        val mid = Place("Afzal Bakers", "poi", "bakery", "Peshawar", LatLon(34.03, 71.52), 10)
        val ranked = SearchQuery.rank("afzal", listOf(far, mid, near), warsak)
        assertEquals(listOf(near, mid, far), ranked)
    }

    @Test
    fun `name matches come before type or area only matches`() {
        val nameMatch = Place("Lady Reading Hospital", "poi", "hospital", "Peshawar", LatLon(34.01, 71.58), 10)
        val typeOnly = Place("Rehman Medical Institute", "poi", "hospital", "Peshawar", LatLon(34.059, 71.509), 10)
        val ranked = SearchQuery.rank("reading", listOf(typeOnly, nameMatch), warsak)
        assertEquals(nameMatch, ranked.first())
    }

    @Test
    fun `typing a city name still gives the city first`() {
        val city = Place("Lahore", "city", "city", null, LatLon(31.55, 74.33), 100)
        val shop = Place("Lahore Shoes", "poi", "shoes", "Peshawar", LatLon(34.061, 71.511), 5)
        assertEquals(city, SearchQuery.rank("lahore", listOf(shop, city), warsak).first())
    }
}
