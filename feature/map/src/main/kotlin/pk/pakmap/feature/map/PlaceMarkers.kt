package pk.pakmap.feature.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.oscim.android.canvas.AndroidBitmap
import org.oscim.core.GeoPoint
import org.oscim.layers.marker.ItemizedLayer
import org.oscim.layers.marker.MarkerInterface
import org.oscim.layers.marker.MarkerItem
import org.oscim.layers.marker.MarkerSymbol
import org.oscim.map.Map
import pk.pakmap.core.location.LatLon

/** A place to mark on the map, e.g. the nearest fuel stations. */
data class PlaceMarker(val name: String, val position: LatLon, val glyph: String, val color: Int)

/**
 * Round badges for the place types the driver picked (fuel, food, …). Unlike the theme's
 * highlight labels they show at every zoom, so nearby places are visible on the driving map
 * and in overview. Tapping one reports it via [onTap].
 */
internal class PlaceMarkers(map: Map, private val density: Float) {

    var onTap: ((PlaceMarker) -> Unit)? = null

    private var shown: List<PlaceMarker> = emptyList()
    private val symbols = HashMap<Pair<String, Int>, MarkerSymbol>()

    val layer = ItemizedLayer(map, ArrayList<MarkerInterface>(),
        MarkerSymbol(AndroidBitmap(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)), MarkerSymbol.HotspotPlace.CENTER, true),
        object : ItemizedLayer.OnItemGestureListener<MarkerInterface> {
            override fun onItemSingleTapUp(index: Int, item: MarkerInterface?): Boolean {
                val place = shown.getOrNull(index) ?: return false
                onTap?.invoke(place)
                return true
            }
            override fun onItemLongPress(index: Int, item: MarkerInterface?) = false
        })

    fun show(places: List<PlaceMarker>) {
        if (places == shown) return
        shown = places
        layer.removeAllItems()
        places.forEachIndexed { i, p ->
            layer.addItem(MarkerItem(i, p.name, null, GeoPoint(p.position.lat, p.position.lon)).apply {
                marker = symbols.getOrPut(p.glyph to p.color) { symbol(p.glyph, p.color) }
            })
        }
        layer.update()
        layer.map().updateMap(true)
    }

    private fun symbol(glyph: String, color: Int): MarkerSymbol =
        MarkerSymbol(AndroidBitmap(badge(glyph, color)), MarkerSymbol.HotspotPlace.CENTER, true)

    /** Coloured disc with a white ring and the type's glyph. */
    private fun badge(glyph: String, color: Int): Bitmap {
        val size = (SIZE_DP * density).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = size / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = SHADOW
        c.drawCircle(r, r + density, r - density, p)
        p.color = Color.WHITE
        c.drawCircle(r, r, r - 2 * density, p)
        p.color = color
        c.drawCircle(r, r, r - 4 * density, p)
        p.color = Color.WHITE
        p.textSize = size * 0.5f
        p.textAlign = Paint.Align.CENTER
        val y = r - (p.descent() + p.ascent()) / 2
        c.drawText(glyph, r, y, p)
        return bmp
    }

    private companion object {
        const val SIZE_DP = 26f
        const val SHADOW = 0x55000000
    }
}
