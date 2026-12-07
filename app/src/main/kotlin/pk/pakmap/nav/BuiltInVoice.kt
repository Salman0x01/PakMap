package pk.pakmap.nav

import android.content.Context
import android.content.res.AssetManager
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import java.io.IOException

/**
 * PakMap's own recorded voice (assets/voice, made by tools/voice/make_voice_clips.py). Many
 * Android 6 head units have no text-to-speech engine, so without this only beeps are heard.
 * Clips play on a background thread (opening audio can block), lowering other audio while
 * they speak; a new clip replaces one still playing.
 */
class BuiltInVoice(context: Context) : AutoCloseable {

    private val assets: AssetManager = context.applicationContext.assets
    private val audio = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val focusListener = AudioManager.OnAudioFocusChangeListener { }
    private val thread = HandlerThread("pakmap-voice").apply { start() }
    private val handler = Handler(thread.looper)
    private var player: MediaPlayer? = null

    /** Clip names in assets/voice, read once. */
    private val clips: Set<String> = try {
        assets.list(FOLDER)?.toSet().orEmpty()
    } catch (e: IOException) {
        emptySet()
    }

    /** Says "Speed limit [limitKmh]. Slow down!"; false if there is no clip for that limit. */
    fun speedWarning(limitKmh: Int): Boolean {
        val clip = speedWarningClip(limitKmh)
        if (clip !in clips) return false
        handler.post { play("$FOLDER/$clip") }
        return true
    }

    override fun close() {
        handler.post { stop() }
        thread.quitSafely()
    }

    private fun play(path: String) {
        stop()
        val p = MediaPlayer()
        try {
            assets.openFd(path).use { fd -> p.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length) }
            @Suppress("DEPRECATION") // Android 6 API
            p.setAudioStreamType(AudioManager.STREAM_MUSIC)
            p.setOnCompletionListener { handler.post { stop() } }
            p.prepare()
            @Suppress("DEPRECATION")
            audio.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            p.start()
            player = p
        } catch (e: Exception) { // IOException / IllegalStateException from a broken clip or busy audio
            Log.w("PakMap", "Voice clip $path failed: ${e.message}")
            p.release()
            abandonFocus()
        }
    }

    private fun stop() {
        player?.let { runCatching { it.stop() }; it.release() }
        if (player != null) abandonFocus()
        player = null
    }

    @Suppress("DEPRECATION") // Android 6 API
    private fun abandonFocus() {
        audio.abandonAudioFocus(focusListener)
    }

    companion object {
        private const val FOLDER = "voice"

        /** Clip file for a limit, e.g. 70 → "speed_limit_70.ogg" (limits are multiples of 5). */
        fun speedWarningClip(limitKmh: Int): String = "speed_limit_$limitKmh.ogg"
    }
}
