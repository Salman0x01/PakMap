package pk.pakmap.feature.map

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import org.oscim.android.canvas.AndroidBitmap
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The player's car: pre-rendered from a real 3D model (Civic Type R FK8, see docs/CREDITS.md)
 * by tools/car/render_car_sprites.py. Pre-rendering gives a true 3D look at zero GPU cost,
 * which matters on 1 GB Android 6 head units.
 *
 * The car grows and shrinks with the map scale at the car ([sizeForScale]), in 2D and 3D,
 * staying narrower than the main road. Sizes are quantised and cached, so zooming
 * costs at most a handful of small bitmaps.
 */
internal class CarSprites(private val res: Resources) {

    enum class View { REAR, TOP }

    private val density = res.displayMetrics.density
    private val rearMaster: Bitmap = withShadow(decode(R.drawable.car_rear), offsetYPx = 3f * MASTER_SCALE)
    private val topMaster: Bitmap = withShadow(decode(R.drawable.car_top), offsetYPx = 2f * MASTER_SCALE)
    private val cache = LinkedHashMap<Pair<View, Int>, AndroidBitmap>(16, 0.75f, true)

    /** Car image of [view] at [widthPx] (quantised), cached. */
    fun get(view: View, widthPx: Int): AndroidBitmap {
        val w = (widthPx / STEP_PX).coerceAtLeast(1) * STEP_PX
        return cache.getOrPut(view to w) {
            val master = if (view == View.REAR) rearMaster else topMaster
            val h = (w.toFloat() * master.height / master.width).roundToInt().coerceAtLeast(1)
            AndroidBitmap(Bitmap.createScaledBitmap(master, w, h, true))
        }.also { trim() }
    }

    /**
     * On-screen sprite width for the map scale *at the car* ([pixelsPerMeter], measured on screen,
     * so it is right in flat 2D and tilted 3D alike). See [widthPx].
     */
    fun sizeForScale(view: View, pixelsPerMeter: Double): Int = widthPx(view, pixelsPerMeter, density)

    companion object {
        /** Pure sizing rule (unit-tested). */
        fun widthPx(view: View, pixelsPerMeter: Double, density: Float): Int {
            // Before the map view is laid out the scale can't be measured (NaN/0): use the
            // reference size; the next frame re-measures.
            val zoomFactor = if (!pixelsPerMeter.isFinite() || pixelsPerMeter <= 0.0) 1.0
            else sqrt(pixelsPerMeter / (REF_PPM_PER_DP * density))
            val rear = view == View.REAR
            val boost = if (rear) REAR_BOOST else 1.0
            val bodyDp = (REF_BODY_DP * boost * zoomFactor).coerceIn(MIN_BODY_DP, MAX_BODY_DP)
            return (bodyDp * density / (if (rear) REAR_BODY_FILL else TOP_BODY_FILL)).roundToInt()
        }

        /**
         * Size follows the map scale gently (square root): true scale would make the car a
         * speck at driving zooms, a fixed icon wouldn't grow/shrink with the roads.
         * Reference: the 2D follow view at street zoom measures ~0.63 px/m per dp.
         */
        private const val REF_PPM_PER_DP = 0.63
        /** Car body width on screen at the reference scale (about half the drawn main road). */
        private const val REF_BODY_DP = 16.0
        private const val MIN_BODY_DP = 11.0
        private const val MAX_BODY_DP = 44.0
        /** Share of each sprite's width that is car body (rest: transparent margin + shadow). */
        private const val TOP_BODY_FILL = 0.40
        private const val REAR_BODY_FILL = 0.85
        /** The tilted 3D view looks at the car from behind and low: draw it a bit larger. */
        private const val REAR_BOOST = 1.4
        /** Ignore size changes smaller than this (avoids flicker at rounding boundaries). */
        const val STEP_PX = 4

        /** Masters are the 192/160 px sprites (≈2x of a 160 dpi screen). */
        private const val MASTER_SCALE = 2f
        /** Black at 37 % opacity (plain ARGB int: no Android call in static init). */
        private const val SHADOW = 0x5F000000
        private const val MAX_CACHED = 12
    }

    private fun trim() {
        while (cache.size > MAX_CACHED) cache.remove(cache.keys.first())
    }

    private fun decode(id: Int): Bitmap =
        BitmapFactory.decodeResource(res, id, BitmapFactory.Options().apply { inScaled = false })

    /** Soft shadow from the car's own silhouette (never a box), at master resolution. */
    private fun withShadow(car: Bitmap, offsetYPx: Float): Bitmap {
        val pad = (6 * MASTER_SCALE).toInt()
        val out = Bitmap.createBitmap(car.width + 2 * pad, car.height + 2 * pad, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val offset = IntArray(2)
        val silhouette = car.extractAlpha(
            Paint().apply { maskFilter = BlurMaskFilter(3.5f * MASTER_SCALE, BlurMaskFilter.Blur.NORMAL) },
            offset,
        )
        c.drawBitmap(silhouette, (pad + offset[0]).toFloat(), pad + offset[1] + offsetYPx, Paint().apply { color = SHADOW })
        silhouette.recycle()
        c.drawBitmap(car, pad.toFloat(), pad.toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))
        car.recycle()
        return out
    }
}
