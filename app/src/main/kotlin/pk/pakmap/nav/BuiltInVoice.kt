package pk.pakmap.nav

import android.content.Context
import android.content.res.AssetManager
import android.util.Log
import pk.pakmap.feature.map.alert.AlertAudio
import java.io.IOException

/**
 * PakMap's own recorded voice (assets/voice, made by tools/voice/make_voice_clips.py). Many
 * Android 6 head units have no text-to-speech engine, so without this only beeps are heard.
 * Clips are plain PCM WAV and play through the shared [AlertAudio] track (never overlapping
 * a beep); the last few are kept in memory.
 */
class BuiltInVoice(context: Context, private val player: AlertAudio) {

    private val assets: AssetManager = context.applicationContext.assets
    private val cache = object : LinkedHashMap<String, ShortArray>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ShortArray>?) = size > CACHE_SIZE
    }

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
        player.speak { load(clip) } // runs on the audio thread
        return true
    }

    private fun load(clip: String): ShortArray? = synchronized(cache) {
        cache[clip] ?: assets.open("$FOLDER/$clip").use { it.readBytes() }
            .let(AlertAudio::pcmFromWav)
            ?.also { cache[clip] = it }
            ?: run { Log.w("PakMap", "Voice clip $clip is not 16 kHz mono PCM"); null }
    }

    companion object {
        private const val FOLDER = "voice"
        private const val CACHE_SIZE = 4

        /** Clip file for a limit, e.g. 70 → "speed_limit_70.wav" (limits are multiples of 5). */
        fun speedWarningClip(limitKmh: Int): String = "speed_limit_$limitKmh.wav"
    }
}
