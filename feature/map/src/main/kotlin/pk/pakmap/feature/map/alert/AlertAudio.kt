package pk.pakmap.feature.map.alert

import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * Every warning sound — beeps and the recorded voice — through ONE audio track on ONE thread.
 *
 * Old head-unit audio stacks (e.g. Allwinner T3, Android 6) stutter ("tttt"), click and stall
 * when a new tone generator / media decoder / audio track is opened for every beep and they
 * overlap. Here the track is opened once, sounds play strictly one at a time, a beep that
 * arrives while something is playing is dropped, PCM is written directly (no decoder), and
 * every sound ends with silence before the track stops (no underrun loop). The track is
 * released after a quiet spell so nothing stays open in the background.
 */
class AlertAudio(context: Context) : AutoCloseable {

    private val audio = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val focusListener = AudioManager.OnAudioFocusChangeListener { }
    private val thread = HandlerThread("pakmap-alert-audio").apply { start() }
    private val handler = Handler(thread.looper)
    private val releaseIdle = Runnable { releaseTrack() }
    private var track: AudioTrack? = null

    /** A sound is queued or playing. */
    @Volatile private var busy = false
    @Volatile private var voiceQueued = false

    /** Lower other audio (radio/music) while the voice speaks. Off by default: on many head
     *  units the focus change switches the amplifier and clicks. */
    @Volatile var duckOthersForVoice = false

    private val beepPcm: ShortArray by lazy { doubleBeep() }

    /** Short double beep; dropped if another sound is still playing. Returns at once. */
    fun beep() {
        if (busy) return
        busy = true
        handler.post { play(beepPcm, duck = false) }
    }

    /**
     * Speaks a recorded clip: [load] runs on the audio thread and returns 16-bit mono PCM at
     * [SAMPLE_RATE] (null = no clip; then a beep is played instead). A queued beep is replaced.
     */
    fun speak(load: () -> ShortArray?) {
        if (voiceQueued) return
        voiceQueued = true
        busy = true
        handler.post {
            voiceQueued = false
            val pcm = try {
                load()
            } catch (e: Exception) { // a damaged clip must never stop the warnings
                Log.w(TAG, "Voice clip unreadable: ${e.message}")
                null
            }
            play(pcm ?: beepPcm, duck = pcm != null && duckOthersForVoice)
        }
    }

    override fun close() {
        handler.removeCallbacksAndMessages(null)
        handler.post { releaseTrack() }
        thread.quitSafely()
    }

    private fun play(pcm: ShortArray, duck: Boolean) {
        handler.removeCallbacks(releaseIdle)
        try {
            val t = track ?: openTrack() ?: return
            if (duck) requestDuck()
            t.play()
            write(t, pcm)
            write(t, ShortArray(TAIL_SILENCE_SAMPLES)) // the track drains silence, never a loop of speech
            t.stop()
            if (duck) abandonDuck()
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Alert audio failed: ${e.message}")
            releaseTrack()
        } finally {
            busy = voiceQueued
            handler.postDelayed(releaseIdle, IDLE_RELEASE_MS)
        }
    }

    private fun write(t: AudioTrack, pcm: ShortArray) {
        var off = 0
        while (off < pcm.size) {
            val n = t.write(pcm, off, pcm.size - off)
            if (n <= 0) throw IllegalStateException("write returned $n")
            off += n
        }
    }

    private fun openTrack(): AudioTrack? {
        val minBuf = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) return null
        @Suppress("DEPRECATION") // AudioTrack.Builder needs API 23+ attributes handling; this form works on every unit
        val t = AudioTrack(
            AudioManager.STREAM_MUSIC, SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, MIN_BUFFER_BYTES), AudioTrack.MODE_STREAM,
        )
        if (t.state != AudioTrack.STATE_INITIALIZED) {
            Log.w(TAG, "No audio track available")
            t.release()
            return null
        }
        track = t
        return t
    }

    private fun releaseTrack() {
        track?.let { runCatching { it.stop() }; it.release() }
        track = null
    }

    @Suppress("DEPRECATION") // Android 6 API
    private fun requestDuck() {
        audio.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
    }

    @Suppress("DEPRECATION")
    private fun abandonDuck() {
        audio.abandonAudioFocus(focusListener)
    }

    companion object {
        private const val TAG = "PakMap"

        /** Rate of all alert audio, incl. the voice clips (tools/voice/make_voice_clips.py). */
        const val SAMPLE_RATE = 16_000

        private const val MIN_BUFFER_BYTES = 8 * 1024
        /** Silence after each sound, longer than the track buffer, so stop() only cuts silence. */
        private const val TAIL_SILENCE_SAMPLES = SAMPLE_RATE / 4
        /** Close the track after this long without sounds. */
        private const val IDLE_RELEASE_MS = 30_000L

        private const val BEEP_HZ = 1_000.0
        private const val BEEP_MS = 130
        private const val BEEP_GAP_MS = 90
        private const val BEEP_LEVEL = 0.55
        private const val FADE_MS = 8

        /** Two short beeps with soft edges (no clicks). */
        fun doubleBeep(): ShortArray {
            val tone = samples(BEEP_MS)
            val gap = samples(BEEP_GAP_MS)
            val fade = samples(FADE_MS)
            val out = ShortArray(tone * 2 + gap)
            for (start in intArrayOf(0, tone + gap)) {
                for (i in 0 until tone) {
                    val edge = min(1.0, min(i, tone - 1 - i) / fade.toDouble())
                    val v = sin(2 * PI * BEEP_HZ * i / SAMPLE_RATE) * BEEP_LEVEL * edge
                    out[start + i] = (v * Short.MAX_VALUE).toInt().toShort()
                }
            }
            return out
        }

        private fun samples(ms: Int) = SAMPLE_RATE * ms / 1000

        /**
         * 16-bit mono PCM from a WAV file's bytes at [SAMPLE_RATE]; null if it is anything else
         * (so a wrong clip falls back to a beep instead of playing at the wrong speed).
         */
        fun pcmFromWav(bytes: ByteArray): ShortArray? {
            if (bytes.size < 44 || String(bytes, 0, 4, Charsets.US_ASCII) != "RIFF" ||
                String(bytes, 8, 4, Charsets.US_ASCII) != "WAVE"
            ) return null
            var pos = 12
            var format: Int? = null
            var channels = 0
            var rate = 0
            var bits = 0
            while (pos + 8 <= bytes.size) {
                val id = String(bytes, pos, 4, Charsets.US_ASCII)
                val size = le32(bytes, pos + 4)
                val body = pos + 8
                if (size < 0 || body + size > bytes.size) return null
                when (id) {
                    "fmt " -> {
                        format = le16(bytes, body)
                        channels = le16(bytes, body + 2)
                        rate = le32(bytes, body + 4)
                        bits = le16(bytes, body + 14)
                    }
                    "data" -> {
                        if (format != 1 || channels != 1 || rate != SAMPLE_RATE || bits != 16) return null
                        return ShortArray(size / 2) { i -> le16(bytes, body + i * 2).toShort() }
                    }
                }
                pos = body + size + (size and 1)
            }
            return null
        }

        private fun le16(b: ByteArray, i: Int) = (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)
        private fun le32(b: ByteArray, i: Int) = le16(b, i) or (le16(b, i + 2) shl 16)
    }
}
