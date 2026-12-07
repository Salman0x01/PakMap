package pk.pakmap.feature.navigation

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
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
 * focus back afterwards. If no engine is available it falls back to a short beep; the
 * instruction is still shown on screen.
 */
class Speaker(context: Context) : Announcer, AutoCloseable {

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
        beepThread?.quitSafely()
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

    /** Fallback when there is no TTS engine; the audio track is released right away. */
    /** Fallback beep, on its own thread: opening audio can block and must never freeze the UI. */
    private var beepThread: android.os.HandlerThread? = null
    private val beepHandler: android.os.Handler by lazy {
        android.os.Handler(android.os.HandlerThread("pakmap-speaker-beep").also { it.start(); beepThread = it }.looper)
    }

    private fun beep() {
        beepHandler.post {
            val tone = try {
                ToneGenerator(AudioManager.STREAM_MUSIC, BEEP_VOLUME)
            } catch (e: RuntimeException) {
                return@post
            }
            tone.startTone(ToneGenerator.TONE_PROP_ACK, BEEP_MS)
            beepHandler.postDelayed({ tone.release() }, BEEP_MS + 300L)
        }
    }

    private companion object {
        const val TAG = "PakMap"
        const val UTTERANCE_PREFIX = "pakmap-"
        const val BEEP_MS = 300
        const val BEEP_VOLUME = 80
        const val SPEECH_RATE = 0.95f
    }
}
