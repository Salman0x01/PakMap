package pk.pakmap.feature.navigation

import android.content.Context
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

/**
 * Speaks prompts with the head unit's own text-to-speech engine (offline; Android 6 units
 * usually ship Pico TTS). While speaking it asks other audio (radio/music) to duck, and gives
 * focus back afterwards. If no engine is available it calls [fallbackBeep] (the app's shared
 * alert player, so beeps never open audio tracks of their own); the instruction is still shown
 * on screen.
 */
class Speaker(context: Context, private val fallbackBeep: () -> Unit) : Announcer, AutoCloseable {

    private val audio = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    private var muted = false
    private val focusListener = AudioManager.OnAudioFocusChangeListener { }

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS && configure()
        if (!ready) Log.w(TAG, "Text-to-speech unavailable (status $status); using beeps")
    }

    override var isMuted: Boolean
        get() = muted
        set(value) {
            muted = value
            if (value) stopSpeaking()
        }

    override fun say(text: String) {
        if (muted) return
        if (!ready) return beep()
        @Suppress("DEPRECATION") // Android 6 API
        audio.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        val result = tts.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), UTTERANCE_PREFIX + text.hashCode())
        if (result != TextToSpeech.SUCCESS) {
            abandonFocus()
            beep()
        }
    }

    override fun close() {
        stopSpeaking()
        tts.shutdown()
    }

    private fun stopSpeaking() {
        tts.stop()
        abandonFocus()
    }

    private fun configure(): Boolean {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) { main.post { if (!tts.isSpeaking) abandonFocus() } }
            @Deprecated("Required override on Android 6")
            override fun onError(utteranceId: String?) { main.post { abandonFocus() } }
        })
        for (locale in listOf(Locale.UK, Locale.US, Locale.ENGLISH)) {
            if (tts.setLanguage(locale) >= TextToSpeech.LANG_AVAILABLE) {
                tts.setSpeechRate(SPEECH_RATE)
                return true
            }
        }
        return false
    }

    @Suppress("DEPRECATION") // Android 6 API
    private fun abandonFocus() {
        audio.abandonAudioFocus(focusListener)
    }

    private fun beep() = fallbackBeep()

    private companion object {
        const val TAG = "PakMap"
        const val UTTERANCE_PREFIX = "pakmap-"
        const val SPEECH_RATE = 0.95f
    }
}
