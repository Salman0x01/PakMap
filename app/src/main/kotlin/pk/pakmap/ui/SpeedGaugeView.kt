package pk.pakmap.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/**
 * Compact round speedometer for the screen corner: arc fills with speed (0–[MAX_KMH]),
 * green normally, red when over the limit. Drawn in code, cheap to redraw.
 */
class SpeedGaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private var speedKmh = -1 // -1 = no GPS
    private var overspeed = false

    private val density = resources.displayMetrics.density
    private val arcBounds = RectF()

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(245, 11, 16, 32) }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(70, 255, 255, 255)
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val speedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }
    private val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#B0BEC5")
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    }

    fun setSpeed(kmh: Int?, isOverspeed: Boolean) {
        val v = kmh ?: -1
        if (v == speedKmh && isOverspeed == overspeed) return
        speedKmh = v
        overspeed = isOverspeed
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val size = min(width, height).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        val stroke = size * 0.075f
        canvas.drawCircle(cx, cy, size / 2f, bgPaint)

        val inset = stroke / 2 + size * 0.06f
        arcBounds.set(cx - size / 2 + inset, cy - size / 2 + inset, cx + size / 2 - inset, cy + size / 2 - inset)
        trackPaint.strokeWidth = stroke
        arcPaint.strokeWidth = stroke
        canvas.drawArc(arcBounds, START_ANGLE, SWEEP, false, trackPaint)

        if (speedKmh > 0) {
            arcPaint.color = if (overspeed) RED else GREEN
            val fraction = (speedKmh / MAX_KMH).coerceIn(0f, 1f)
            canvas.drawArc(arcBounds, START_ANGLE, SWEEP * fraction, false, arcPaint)
        }

        speedPaint.textSize = size * 0.36f
        speedPaint.color = if (overspeed) RED else Color.WHITE
        val text = if (speedKmh < 0) "--" else speedKmh.toString()
        canvas.drawText(text, cx, cy + size * 0.11f, speedPaint)

        unitPaint.textSize = size * 0.12f
        canvas.drawText("km/h", cx, cy + size * 0.30f, unitPaint)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val d = (DEFAULT_SIZE_DP * density).toInt()
        setMeasuredDimension(resolveSize(d, widthMeasureSpec), resolveSize(d, heightMeasureSpec))
    }

    private companion object {
        const val MAX_KMH = 160f
        const val START_ANGLE = 135f
        const val SWEEP = 270f
        const val DEFAULT_SIZE_DP = 96
        val GREEN = Color.parseColor("#00E676")
        val RED = Color.parseColor("#FF1744")
    }
}
