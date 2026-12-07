package pk.pakmap.feature.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import org.oscim.android.canvas.AndroidBitmap
import org.oscim.backend.canvas.Paint.Cap
import org.oscim.core.BoundingBox
import org.oscim.core.GeoPoint
import org.oscim.layers.PathLayer
import org.oscim.layers.marker.ItemizedLayer
import org.oscim.layers.marker.MarkerInterface
import org.oscim.layers.marker.MarkerItem
import org.oscim.layers.marker.MarkerSymbol
import org.oscim.map.Layers
import org.oscim.map.Map
import org.oscim.theme.styles.LineStyle
import pk.pakmap.core.location.LatLon

/**
 * Draws the active route: a solid violet line with a dark outline (readable on day and night
 * themes, and thin enough that both sides of a divided road stay distinct), pins for stops and
 * the destination, and a badge at the next turn so U-turns and junctions are obvious on the map.
 * The part already driven is trimmed away as the car moves.
 */
internal class RouteOverlay(private val map: Map, density: Float) {

    private val casing = PathLayer(map, LineStyle(CASING_COLOR, 9f * density, Cap.ROUND))
    private val core = PathLayer(map, LineStyle(CORE_COLOR, 5.5f * density, Cap.ROUND))
    // Game-style arrow painted on the road at the next turn: white with a dark edge, above the
    // violet route so it reads at a glance in 2D, 3D and the cockpit view.
    private val arrowCasing = PathLayer(map, LineStyle(ARROW_CASING, 13f * density, Cap.ROUND))
    private val arrowCore = PathLayer(map, LineStyle(ARROW_COLOR, 8f * density, Cap.ROUND))
    private val headCasing = PathLayer(map, LineStyle(ARROW_CASING, 13f * density, Cap.ROUND))
    private val headCore = PathLayer(map, LineStyle(ARROW_COLOR, 8f * density, Cap.ROUND))
    private var arrowIndex: Int? = null

    private val pins = ItemizedLayer(map, ArrayList<MarkerInterface>(),
        MarkerSymbol(AndroidBitmap(pin(density, DEST_COLOR)), MarkerSymbol.HotspotPlace.BOTTOM_CENTER, true), null)
    private val stopSymbol = MarkerSymbol(AndroidBitmap(pin(density, STOP_COLOR)), MarkerSymbol.HotspotPlace.BOTTOM_CENTER, true)
    private val turnBadge = ItemizedLayer(map, ArrayList<MarkerInterface>(),
        MarkerSymbol(AndroidBitmap(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)), MarkerSymbol.HotspotPlace.CENTER, true), null)

    private var lats = DoubleArray(0)
    private var lons = DoubleArray(0)
    private var badgeKey: Any? = null

    /** Adds the layers (call before the car layer so the car draws on top). */
    fun addTo(layers: Layers) {
        layers.add(casing)
        layers.add(core)
        layers.add(arrowCasing)
        layers.add(headCasing)
        layers.add(arrowCore)
        layers.add(headCore)
        layers.add(pins)
        layers.add(turnBadge)
    }

    fun show(routeLats: DoubleArray, routeLons: DoubleArray, stops: List<LatLon>) {
        lats = routeLats
        lons = routeLons
        setPath(0, null)
        pins.removeAllItems()
        stops.forEachIndexed { i, s ->
            val item = MarkerItem(i, null, null, GeoPoint(s.lat, s.lon))
            if (i < stops.lastIndex) item.marker = stopSymbol // destination uses the default pin
            pins.addItem(item)
        }
        pins.update()
        setTurnBadge(null, null, null)
        setTurnArrow(null)
        map.updateMap(true)
    }

    /** Paints the turn arrow at route point [index] (null hides it). */
    fun setTurnArrow(index: Int?) {
        if (index == arrowIndex) return
        arrowIndex = index
        val shape = index?.let { TurnArrow.shape(lats, lons, it) }
        if (shape == null) {
            listOf(arrowCasing, arrowCore, headCasing, headCore).forEach { it.clearPath() }
        } else {
            val shaft = shape.shaftLats.indices.map { GeoPoint(shape.shaftLats[it], shape.shaftLons[it]) }
            val head = shape.headLats.indices.map { GeoPoint(shape.headLats[it], shape.headLons[it]) }
            arrowCasing.setPoints(shaft)
            arrowCore.setPoints(shaft)
            headCasing.setPoints(head)
            headCore.setPoints(head)
        }
        map.updateMap(true)
    }

    /** Hides the part already driven: route starts at the car's snapped position. */
    fun trim(fromSegment: Int, carLat: Double, carLon: Double) {
        if (lats.isEmpty()) return
        setPath(fromSegment + 1, GeoPoint(carLat, carLon))
    }

    /**
     * Shows [icon] at the next turn (or hides it when [key] is null).
     * [key] identifies the maneuver so the bitmap is only rebuilt when the turn changes.
     */
    fun setTurnBadge(key: Any?, at: LatLon?, icon: Bitmap?) {
        if (key == badgeKey) return
        badgeKey = key
        turnBadge.removeAllItems()
        if (key != null && at != null && icon != null) {
            val item = MarkerItem(key, null, null, GeoPoint(at.lat, at.lon))
            item.marker = MarkerSymbol(AndroidBitmap(icon), MarkerSymbol.HotspotPlace.CENTER, true)
            turnBadge.addItem(item)
        }
        turnBadge.update()
        map.updateMap(true)
    }

    fun clear() {
        lats = DoubleArray(0)
        lons = DoubleArray(0)
        casing.clearPath()
        core.clearPath()
        pins.removeAllItems()
        pins.update()
        setTurnBadge(null, null, null)
        setTurnArrow(null)
        map.updateMap(true)
    }

    fun bounds(): BoundingBox? {
        if (lats.isEmpty()) return null
        return BoundingBox(lats.min(), lons.min(), lats.max(), lons.max())
    }

    private fun setPath(from: Int, head: GeoPoint?) {
        val pts = ArrayList<GeoPoint>(lats.size - from + 1)
        head?.let(pts::add)
        for (i in from.coerceAtMost(lats.size - 1) until lats.size) pts += GeoPoint(lats[i], lons[i])
        casing.setPoints(pts)
        core.setPoints(pts)
    }

    private companion object {
        // Soft violet: clearly "the route" without glaring on the calm map themes.
        val CORE_COLOR = Color.parseColor("#9B6BE0")
        val CASING_COLOR = Color.parseColor("#3E2A66")
        val DEST_COLOR = Color.parseColor("#8E5CD6")
        val STOP_COLOR = Color.parseColor("#D9A441")
        val ARROW_COLOR = Color.parseColor("#FFFFFF")
        val ARROW_CASING = Color.parseColor("#2A1F4A")

        /** Map pin drawn in code: coloured drop with white ring. */
        fun pin(density: Float, color: Int): Bitmap {
            val w = (30 * density).toInt()
            val h = (42 * density).toInt()
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val r = w * 0.42f
            val cx = w / 2f
            val cy = r + w * 0.06f
            val drop = Path().apply {
                addCircle(cx, cy, r, Path.Direction.CW)
                moveTo(cx - r * 0.6f, cy + r * 0.75f)
                lineTo(cx, h.toFloat() - 1)
                lineTo(cx + r * 0.6f, cy + r * 0.75f)
                close()
            }
            p.color = color
            c.drawPath(drop, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = w * 0.08f
            p.color = Color.WHITE
            c.drawCircle(cx, cy, r * 0.45f, p)
            return bmp
        }
    }
}
