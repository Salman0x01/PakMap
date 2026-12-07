package pk.pakmap.feature.map.road

/**
 * Decides when to warn about speeding:
 * - warns when speed > limit + [toleranceKmh],
 * - clears only after dropping [HYSTERESIS_KMH] below the trigger (no flicker at the edge),
 * - beeps more often the faster you are over the limit: every [beepSlowMs] when up to
 *   [MID_OVER_KMH] over, every [beepMidMs] up to [FAST_OVER_KMH] over, every [beepFastMs] beyond,
 * - says "Speed limit X. Slow down!" every [voiceMs] while still too fast.
 * A beep is skipped when the voice speaks at the same moment (they would talk over each other).
 */
class OverspeedMonitor(
    var toleranceKmh: Int = 5,
    var beepSlowMs: Long = 10_000L,
    var beepMidMs: Long = 5_000L,
    var beepFastMs: Long = 2_000L,
    var voiceMs: Long = 5_000L,
) {

    /** What to play now. [started]/[ended] mark the warning switching on/off. */
    data class Alert(val beep: Boolean, val voice: Boolean, val started: Boolean = false, val ended: Boolean = false) {
        companion object {
            val NONE = Alert(beep = false, voice = false)
        }
    }

    var isOverspeed = false
        private set

    private var lastBeepAt = 0L
    private var lastVoiceAt = 0L

    fun update(speedKmh: Float, limitKmh: Int?, nowMs: Long): Alert {
        if (limitKmh == null) return end()
        val trigger = limitKmh + toleranceKmh
        if (!isOverspeed) {
            if (speedKmh <= trigger) return Alert.NONE
            isOverspeed = true
            lastBeepAt = nowMs
            lastVoiceAt = nowMs
            return Alert(beep = true, voice = true, started = true)
        }
        if (speedKmh <= trigger - HYSTERESIS_KMH) return end()

        val voice = nowMs - lastVoiceAt >= voiceMs
        if (voice) lastVoiceAt = nowMs
        val beep = !voice && nowMs - lastBeepAt >= beepIntervalMs(speedKmh - limitKmh)
        if (beep || voice) lastBeepAt = nowMs
        return if (beep || voice) Alert(beep, voice) else Alert.NONE
    }

    /** Beep interval for being [overByKmh] over the limit (faster = more urgent). */
    fun beepIntervalMs(overByKmh: Float): Long = when {
        overByKmh > FAST_OVER_KMH -> beepFastMs
        overByKmh > MID_OVER_KMH -> beepMidMs
        else -> beepSlowMs
    }

    private fun end(): Alert {
        if (!isOverspeed) return Alert.NONE
        isOverspeed = false
        return Alert(beep = false, voice = false, ended = true)
    }

    companion object {
        const val HYSTERESIS_KMH = 3
        const val MID_OVER_KMH = 10f
        const val FAST_OVER_KMH = 20f
    }
}
