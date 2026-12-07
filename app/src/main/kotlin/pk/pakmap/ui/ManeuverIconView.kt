package pk.pakmap.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.util.AttributeSet
import android.view.View
import pk.pakmap.feature.navigation.Maneuver
import kotlin.math.min

/** The big turn arrow in the navigation card (see [ManeuverIcons]). */
class ManeuverIconView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private var maneuver: Maneuver? = null

    fun setManeuver(m: Maneuver?) {
        if (m == maneuver) return
        maneuver = m
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val m = maneuver ?: return
        val s = min(width, height).toFloat()
        canvas.save()
        canvas.translate((width - s) / 2, (height - s) / 2)
        ManeuverIcons.draw(canvas, s, m, Color.WHITE)
        canvas.restore()
    }
}
