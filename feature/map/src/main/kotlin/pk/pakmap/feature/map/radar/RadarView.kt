package pk.pakmap.feature.map.radar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.min

/**
 * GTA-style round radar: roads around the car as simple lines (main roads bright, streets
 * dim), the route in violet, heading-up, car arrow in the centre. Shows a wider area than the
 * main map and widens with speed. Roads are drawn ONCE per reload into a small bitmap
 * ([METRES_PER_PX] per pixel); each frame only rotates/scales that picture, plus the route
 * line, at most every [FRAME_MS]: cheap on a 750 MB head unit.
 */
class RadarView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    private val density = resources.displayMetrics.density

    private class Layer(val originLat: Double, val originLon: Double, val path: Path)

    private var roadsBitmap: Bitmap? = null
    private var roadsLat = 0.0
    private var roadsLon = 0.0
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var route: Layer? = null

    /** Trip destination (route end), NaN = none. */
    private var destLat = Double.NaN
    private var destLon = 0.0
    private val pinFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#9B6BE0") }
    private val pinEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeWidth = 2f * resources.displayMetrics.density
    }
    private val pointer = Path()

    private var carLat = Double.NaN
    private var carLon = 0.0
    private var heading = 0f
    private var metersAcross = MIN_RANGE_M
    private var lastDrawMs = 0L

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#D9141A24") }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#E60B1020")
        strokeWidth = 3f * density
    }
    private val routePaint = linePaint("#9B6BE0")
    private val car = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val carEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#2A1F4A")
        strokeWidth = 1.5f * density
    }
    private val clip = Path()
    private val arrow = Path()

    /** New road picture from [RadarSource] (drawn on its background thread). */
    internal fun setRoads(roads: RadarSource.Roads) {
        roadsBitmap?.takeIf { it !== roads.bitmap }?.recycle()
        roadsBitmap = roads.bitmap
        roadsLat = roads.originLat
        roadsLon = roads.originLon
        invalidate()
    }

    private var routeLats = DoubleArray(0)
    private var routeLons = DoubleArray(0)

    fun setRoute(lats: DoubleArray, lons: DoubleArray) {
        if (lats.size < 2) return clearRoute()
        routeLats = lats
        routeLons = lons
        destLat = lats.last()
        destLon = lons.last()
        buildRoute(0, Double.NaN, 0.0)
    }

    /** Hides the part already driven, like the main map: route from the car onwards. */
    fun trimRoute(fromSegment: Int, carLat: Double, carLon: Double) {
        if (routeLats.size < 2) return
        buildRoute((fromSegment + 1).coerceIn(0, routeLats.size - 1), carLat, carLon)
    }

    private fun buildRoute(from: Int, headLat: Double, headLon: Double) {
        val oLat = routeLats[from]
        val oLon = routeLons[from]
        val kx = M_PER_DEG_LAT * cos(Math.toRadians(oLat))
        val p = Path()
        fun add(lat: Double, lon: Double, first: Boolean) {
            val x = ((lon - oLon) * kx).toFloat()
            val y = ((lat - oLat) * M_PER_DEG_LAT).toFloat()
            if (first) p.moveTo(x, y) else p.lineTo(x, y)
        }
        if (!headLat.isNaN()) add(headLat, headLon, true)
        for (i in from until routeLats.size) add(routeLats[i], routeLons[i], i == from && headLat.isNaN())
        route = Layer(oLat, oLon, p)
        invalidate()
    }

    fun clearRoute() {
        route = null
        routeLats = DoubleArray(0)
        routeLons = DoubleArray(0)
        destLat = Double.NaN
        invalidate()
    }

    /** Car position and heading; [speedKmh] sets the range (wider when faster). */
    fun setPose(lat: Double, lon: Double, headingDeg: Float, speedKmh: Float) {
        carLat = lat
        carLon = lon
        heading = headingDeg
        metersAcross = (MIN_RANGE_M + speedKmh.coerceIn(0f, 120f) / 120f * (MAX_RANGE_M - MIN_RANGE_M))
        val now = SystemClock.uptimeMillis()
        if (now - lastDrawMs >= FRAME_MS) {
            lastDrawMs = now
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val size = min(width, height).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        val r = size / 2f
        canvas.drawCircle(cx, cy, r, bg)
        if (!carLat.isNaN()) {
            val scale = size / metersAcross.toFloat() // px per metre
            canvas.save()
            clip.reset()
            clip.addCircle(cx, cy, r - ring.strokeWidth, Path.Direction.CW)
            canvas.clipPath(clip)
            canvas.translate(cx, cy + r * CAR_OFFSET) // car a little below centre: more ahead
            canvas.rotate(-heading)                   // heading-up
            canvas.scale(scale, -scale)               // metres, north up
            drawRoads(canvas, scale)
            drawLayer(canvas, route, routePaint, 4.5f, scale)
            canvas.restore()
        }
        canvas.drawCircle(cx, cy, r - ring.strokeWidth / 2, ring)
        if (!carLat.isNaN()) drawDestination(canvas, cx, cy, r, size / metersAcross.toFloat())
        drawCar(canvas, cx, cy + r * CAR_OFFSET)
    }

    private fun drawLayer(canvas: Canvas, layer: Layer?, paint: Paint, widthDp: Float, scale: Float) {
        layer ?: return
        val kx = M_PER_DEG_LAT * cos(Math.toRadians(carLat))
        val dx = ((layer.originLon - carLon) * kx).toFloat()
        val dy = ((layer.originLat - carLat) * M_PER_DEG_LAT).toFloat()
        paint.strokeWidth = widthDp * density / scale // constant on screen despite the scale
        canvas.save()
        canvas.translate(dx, dy)
        canvas.drawPath(layer.path, paint)
        canvas.restore()
    }

    /** The cached road picture, placed by its origin relative to the car (canvas is in metres). */
    private fun drawRoads(canvas: Canvas, scale: Float) {
        val bmp = roadsBitmap ?: return
        val kx = M_PER_DEG_LAT * cos(Math.toRadians(carLat))
        val dx = ((roadsLon - carLon) * kx).toFloat()
        val dy = ((roadsLat - carLat) * M_PER_DEG_LAT).toFloat()
        canvas.save()
        canvas.translate(dx, dy)
        canvas.scale(METRES_PER_PX, -METRES_PER_PX) // back to bitmap pixels, y down
        canvas.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, bitmapPaint)
        canvas.restore()
    }

    /**
     * GTA-style waypoint: the destination pin where it is on the radar, or, when it is further
     * away, pinned to the radar's rim in its direction with a small pointer.
     */
    private fun drawDestination(canvas: Canvas, cx: Float, cy: Float, r: Float, scale: Float) {
        if (destLat.isNaN()) return
        val kx = M_PER_DEG_LAT * cos(Math.toRadians(carLat))
        val east = ((destLon - carLon) * kx).toFloat() * scale
        val north = ((destLat - carLat) * M_PER_DEG_LAT).toFloat() * scale
        // Same transform as the map layers: heading-up rotation, screen y grows downwards.
        val a = Math.toRadians(-heading.toDouble())
        val vx = east
        val vy = -north
        val sx = (vx * kotlin.math.cos(a) - vy * kotlin.math.sin(a)).toFloat()
        val sy = (vx * kotlin.math.sin(a) + vy * kotlin.math.cos(a)).toFloat()
        val carY = cy + r * CAR_OFFSET
        var px = cx + sx
        var py = carY + sy
        val pinR = 5.5f * density
        val maxR = r - ring.strokeWidth - pinR - 2f * density
        val fromCx = px - cx
        val fromCy = py - cy
        val dist = kotlin.math.hypot(fromCx, fromCy)
        val offRadar = dist > maxR
        if (offRadar) { // clamp to the rim, keep the direction
            px = cx + fromCx / dist * maxR
            py = cy + fromCy / dist * maxR
        }
        canvas.drawCircle(px, py, pinR, pinFill)
        canvas.drawCircle(px, py, pinR, pinEdge)
        if (offRadar) {
            val ux = fromCx / dist
            val uy = fromCy / dist
            val tip = pinR + 6f * density
            pointer.reset()
            pointer.moveTo(px + ux * tip, py + uy * tip)
            pointer.lineTo(px + ux * pinR - uy * pinR * 0.8f, py + uy * pinR + ux * pinR * 0.8f)
            pointer.lineTo(px + ux * pinR + uy * pinR * 0.8f, py + uy * pinR - ux * pinR * 0.8f)
            pointer.close()
            canvas.drawPath(pointer, pinFill)
        }
    }

    private fun drawCar(canvas: Canvas, x: Float, y: Float) {
        val s = 7f * density
        arrow.reset()
        arrow.moveTo(x, y - s * 1.3f)
        arrow.lineTo(x + s, y + s)
        arrow.lineTo(x, y + s * 0.45f)
        arrow.lineTo(x - s, y + s)
        arrow.close()
        canvas.drawPath(arrow, car)
        canvas.drawPath(arrow, carEdge)
    }

    internal companion object Renderer {
        /** Draws road lines (metres around the origin) into a fresh bitmap; any thread. */
        fun render(major: List<FloatArray>, minor: List<FloatArray>, radiusM: Double): Bitmap {
            val px = (2 * radiusM / METRES_PER_PX).toInt()
            val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.translate(px / 2f, px / 2f)
            c.scale(1f / METRES_PER_PX, -1f / METRES_PER_PX) // metres, north up
            c.drawPath(toPath(minor), stroke(MINOR_COLOR, MINOR_PX * METRES_PER_PX))
            c.drawPath(toPath(major), stroke(MAJOR_COLOR, MAJOR_PX * METRES_PER_PX))
            return bmp
        }

        private fun stroke(color: String, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.parseColor(color)
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = width
        }

        private fun toPath(lines: List<FloatArray>): Path = Path().apply {
            for (pts in lines) {
                moveTo(pts[0], pts[1])
                var i = 2
                while (i < pts.size) {
                    lineTo(pts[i], pts[i + 1])
                    i += 2
                }
            }
        }

        const val M_PER_DEG_LAT = 111_000.0
        /** Radar diameter in metres when stopped, and at 120 km/h. */
        const val MIN_RANGE_M = 700.0
        const val MAX_RANGE_M = 1_800.0
        /** Car drawn this fraction of the radius below centre (GTA-like: more road ahead). */
        const val CAR_OFFSET = 0.2f
        /** ~10 fps redraw: plenty for a radar. */
        const val FRAME_MS = 100L
        /** Road picture resolution: 2 x 2.5 km at 6 m/px ≈ 830 px square (2.7 MB). */
        const val METRES_PER_PX = 6f
        const val MINOR_PX = 1.6f
        const val MAJOR_PX = 3f
        const val MINOR_COLOR = "#5E6A80"
        const val MAJOR_COLOR = "#D5DCE8"
    }


    private fun linePaint(color: String) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = Color.parseColor(color)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

}
