package pk.pakmap.feature.map

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/** Text for the zoom readout: magnification relative to the automatic zoom ("1×", "2×", "0.5×", "1.41×"). */
object ZoomLabel {

    fun factor(factor: Double): String {
        val hundredths = (factor * 100).roundToLong()
        val text = if (hundredths % 100 == 0L) {
            (hundredths / 100).toString()
        } else {
            String.format(Locale.US, "%.2f", hundredths / 100.0).trimEnd('0').trimEnd('.')
        }
        return "$text×"
    }

    /** True when [factor] is the automatic zoom (within rounding). */
    fun isOne(factor: Double): Boolean = abs(factor - 1.0) < ONE_TOLERANCE

    private const val ONE_TOLERANCE = 0.005
}
