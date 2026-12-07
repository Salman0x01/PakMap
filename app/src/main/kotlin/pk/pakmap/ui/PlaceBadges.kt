package pk.pakmap.ui

import android.graphics.Color
import pk.pakmap.feature.map.PlaceMarker
import pk.pakmap.feature.search.Place
import pk.pakmap.feature.search.PoiFilter

/**
 * How each place type looks as a map badge. Glyphs are limited to symbols present in
 * Android 6's emoji font (Unicode 6), so none render as empty boxes on the head unit.
 */
object PlaceBadges {

    private class Style(val glyph: String, val color: Int)

    private val styles: Map<PoiFilter, Style> = mapOf(
        PoiFilter.FUEL to Style("⛽", Color.parseColor("#C8743A")),
        PoiFilter.FOOD to Style("🍴", Color.parseColor("#C9506B")),
        PoiFilter.HOTEL to Style("🏨", Color.parseColor("#6A5ACD")),
        PoiFilter.HOSPITAL to Style("✚", Color.parseColor("#D64545")),
        PoiFilter.PHARMACY to Style("💊", Color.parseColor("#3E9E7A")),
        PoiFilter.ATM to Style("🏧", Color.parseColor("#3B7DB8")),
        PoiFilter.POLICE to Style("🚓", Color.parseColor("#2F4F8F")),
        PoiFilter.MOSQUE to Style("☪", Color.parseColor("#2E8B57")),
        PoiFilter.PARKING to Style("P", Color.parseColor("#4A78C2")),
        PoiFilter.CAR to Style("🔧", Color.parseColor("#707A86")),
        PoiFilter.MARKET to Style("🏪", Color.parseColor("#B0803A")),
        PoiFilter.SHOP to Style("👜", Color.parseColor("#9A5BB0")),
    )

    /** Badge for a nearby-search result, or null if its category isn't a selectable type. */
    fun marker(place: Place): PlaceMarker? {
        val filter = PoiFilter.entries.firstOrNull { place.category in it.dbCategories } ?: return null
        val style = styles[filter] ?: return null
        return PlaceMarker(place.name, place.position, style.glyph, style.color)
    }
}
