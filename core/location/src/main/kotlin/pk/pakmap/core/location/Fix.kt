package pk.pakmap.core.location

/**
 * One processed GPS position. Plain Kotlin (no android.location types) so all
 * driving logic can be unit-tested on the PC.
 *
 * @property speedKmh smoothed ground speed, always present (estimated if the GPS chip gives none)
 * @property headingDeg direction of travel 0..360 (0 = north), or null when unknown / standing still
 */
data class Fix(
    val lat: Double,
    val lon: Double,
    val timeMs: Long,
    val accuracyM: Float,
    val speedKmh: Float,
    val headingDeg: Float?,
)
