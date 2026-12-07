package pk.pakmap.feature.map.alert

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.HandlerThread
import android.util.Log

/**
 * Short warning beeps using Android's built-in tone generator — works offline, with no
 * text-to-speech engine and no sound files.
 *
 * The audio track is opened only while a beep plays and released right after, so the head
 * unit's audio (radio, music) is never held open in the background.
 *
 * Everything runs on its own background thread: opening an audio track can block for seconds
 * on a busy (or missing) audio system, and doing it on the UI thread froze the app
 * ("isn't responding") during repeated overspeed beeps.
 */
class AlertSound : AutoCloseable {

    private val thread = HandlerThread("pakmap-beep").apply { start() }
    private val audio = Handler(thread.looper)
    private var tone: ToneGenerator? = null
    private val release = Runnable { releaseTone() }

    /** Returns at once; the beep is played on the audio thread (skipped if one is still queued). */
    fun overspeed() {
        if (audio.hasMessages(BEEP)) return
        audio.sendMessage(android.os.Message.obtain(audio) { beep(ToneGenerator.TONE_PROP_BEEP2, OVERSPEED_MS) }.apply { what = BEEP })
    }

    private fun beep(type: Int, durationMs: Int) {
        audio.removeCallbacks(release)
        val t = tone ?: try {
            ToneGenerator(AudioManager.STREAM_MUSIC, VOLUME).also { tone = it }
        } catch (e: RuntimeException) {
            Log.w("PakMap", "Tone generator unavailable", e) // no free audio track on this unit
            return
        }
        t.startTone(type, durationMs)
        audio.postDelayed(release, durationMs + RELEASE_DELAY_MS)
    }

    private fun releaseTone() {
        tone?.release()
        tone = null
    }

    override fun close() {
        audio.removeCallbacksAndMessages(null)
        audio.post { releaseTone() }
        thread.quitSafely()
    }

    private companion object {
        const val VOLUME = 90
        const val OVERSPEED_MS = 400
        const val RELEASE_DELAY_MS = 300L
        const val BEEP = 1
    }
}
