package pk.pakmap.ui

import android.content.Context
import android.graphics.Matrix
import android.util.AttributeSet
import android.widget.ImageView

/**
 * Scales its image to fill the view's width and pins it to the bottom; anything taller than
 * the view is cut off at the top. Used for the cockpit dashboard: on screens wider than the
 * image, the roof lining is cropped rather than leaving empty side bars.
 */
class BottomCropImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ImageView(context, attrs) {

    private val fit = Matrix()

    init {
        scaleType = ScaleType.MATRIX
    }

    override fun setFrame(l: Int, t: Int, r: Int, b: Int): Boolean {
        val changed = super.setFrame(l, t, r, b)
        updateMatrix()
        return changed
    }

    override fun setImageDrawable(drawable: android.graphics.drawable.Drawable?) {
        super.setImageDrawable(drawable)
        updateMatrix()
    }

    private fun updateMatrix() {
        val d = drawable ?: return
        val vw = width - paddingLeft - paddingRight
        val vh = height - paddingTop - paddingBottom
        if (vw <= 0 || vh <= 0 || d.intrinsicWidth <= 0) return
        val scale = maxOf(vw.toFloat() / d.intrinsicWidth, vh.toFloat() / d.intrinsicHeight)
        fit.setScale(scale, scale)
        fit.postTranslate((vw - d.intrinsicWidth * scale) / 2f, vh - d.intrinsicHeight * scale)
        imageMatrix = fit
    }
}
