package pk.pakmap.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import pk.pakmap.feature.navigation.Maneuver
import pk.pakmap.feature.navigation.ManeuverType
import kotlin.math.cos
import kotlin.math.sin

/**
 * Turn arrows, drawn in code in a unit square (any size, any colour):
 * used by the turn card ([ManeuverIconView]) and the badge shown on the map at the turn.
 * Pakistan drives on the left: U-turns and roundabouts go clockwise.
 */
object ManeuverIcons {

    fun draw(c: Canvas, s: Float, m: Maneuver, color: Int) {
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = s * 0.10f
            this.color = color
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val p = Path()
        val cx = s * 0.5f

        fun head(tipX: Float, tipY: Float, angleDeg: Float) {
            // Triangle pointing towards angleDeg (0 = up, 90 = right).
            val a = Math.toRadians(angleDeg.toDouble())
            val len = s * 0.22f
            val half = s * 0.16f
            val bx = tipX - (sin(a) * len).toFloat()
            val by = tipY + (cos(a) * len).toFloat()
            val px = (cos(a) * half).toFloat()
            val py = (sin(a) * half).toFloat()
            val t = Path()
            t.moveTo(tipX, tipY)
            t.lineTo(bx + px, by + py)
            t.lineTo(bx - px, by - py)
            t.close()
            c.drawPath(t, fill)
        }

        /** Stem from the bottom, then a rounded bend towards [angle]. */
        fun bend(angle: Float) {
            val mid = s * 0.52f
            val a = Math.toRadians(angle.toDouble())
            val len = s * 0.30f
            val ex = cx + (sin(a) * len).toFloat()
            val ey = mid - (cos(a) * len).toFloat()
            p.reset()
            p.moveTo(cx, s * 0.92f)
            p.lineTo(cx, mid + s * 0.10f)
            p.quadTo(cx, mid, cx + (sin(a) * s * 0.10f).toFloat(), mid - (cos(a) * s * 0.10f).toFloat())
            p.lineTo(ex - (sin(a) * s * 0.12f).toFloat(), ey + (cos(a) * s * 0.12f).toFloat())
            c.drawPath(p, stroke)
            head(ex, ey, angle)
        }

        when (m.type) {
            ManeuverType.STRAIGHT -> {
                c.drawLine(cx, s * 0.92f, cx, s * 0.30f, stroke)
                head(cx, s * 0.10f, 0f)
            }
            ManeuverType.TURN_LEFT -> bend(-90f)
            ManeuverType.TURN_RIGHT -> bend(90f)
            ManeuverType.TURN_SLIGHT_LEFT, ManeuverType.KEEP_LEFT, ManeuverType.EXIT_LEFT -> bend(-45f)
            ManeuverType.TURN_SLIGHT_RIGHT, ManeuverType.KEEP_RIGHT, ManeuverType.EXIT_RIGHT -> bend(45f)
            ManeuverType.TURN_SHARP_LEFT -> bend(-135f)
            ManeuverType.TURN_SHARP_RIGHT -> bend(135f)
            ManeuverType.U_TURN -> {
                // Up on the left, over the top, back down on the right.
                val l = s * 0.32f
                val r = s * 0.68f
                p.reset()
                p.moveTo(l, s * 0.92f)
                p.lineTo(l, s * 0.40f)
                p.arcTo(RectF(l, s * 0.22f, r, s * 0.58f), 180f, 180f)
                p.lineTo(r, s * 0.58f)
                c.drawPath(p, stroke)
                head(r, s * 0.82f, 180f)
            }
            ManeuverType.ROUNDABOUT -> {
                val ry = s * 0.42f
                val rr = s * 0.20f
                c.drawCircle(cx, ry, rr, stroke)
                c.drawLine(cx, s * 0.94f, cx, ry + rr, stroke)
                if (m.exit > 0) {
                    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = color
                        textAlign = Paint.Align.CENTER
                        textSize = s * 0.24f
                        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                    }
                    c.drawText(m.exit.toString(), cx, ry + s * 0.085f, text)
                }
            }
            ManeuverType.ARRIVE -> {
                c.drawLine(s * 0.34f, s * 0.92f, s * 0.34f, s * 0.12f, stroke)
                p.reset()
                p.moveTo(s * 0.34f, s * 0.14f)
                p.lineTo(s * 0.80f, s * 0.28f)
                p.lineTo(s * 0.34f, s * 0.44f)
                p.close()
                c.drawPath(p, fill)
            }
        }
    }

    /** Round map badge: white disc, violet ring, dark arrow — readable on day and night maps. */
    fun badge(m: Maneuver, sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = sizePx / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.argb(90, 0, 0, 0)
        c.drawCircle(r, r + sizePx * 0.03f, r * 0.96f, paint)
        paint.color = Color.WHITE
        c.drawCircle(r, r, r * 0.92f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = sizePx * 0.07f
        paint.color = Color.parseColor("#9B6BE0")
        c.drawCircle(r, r, r * 0.86f, paint)
        val inset = sizePx * 0.22f
        c.save()
        c.translate(inset, inset)
        draw(c, sizePx - 2 * inset, m, Color.parseColor("#2E2A3A"))
        c.restore()
        return bmp
    }
}
