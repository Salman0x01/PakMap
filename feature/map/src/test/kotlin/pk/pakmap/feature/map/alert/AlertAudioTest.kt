package pk.pakmap.feature.map.alert

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AlertAudioTest {

    private fun wav(rate: Int, channels: Int, bits: Int, samples: ShortArray, extraChunk: Boolean = false): ByteArray {
        val data = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply { samples.forEach { putShort(it) } }.array()
        val out = ByteArrayOutputStream()
        fun le(n: Int, size: Int) = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply { if (size == 2) putShort(n.toShort()) else putInt(n) }.array()
        val fmt = le(1, 2) + le(channels, 2) + le(rate, 4) + le(rate * channels * bits / 8, 4) + le(channels * bits / 8, 2) + le(bits, 2)
        val list = if (extraChunk) "LIST".toByteArray() + le(3, 4) + byteArrayOf(1, 2, 3, 0) else ByteArray(0)
        val body = "WAVE".toByteArray() + "fmt ".toByteArray() + le(16, 4) + fmt + list + "data".toByteArray() + le(data.size, 4) + data
        out.write("RIFF".toByteArray()); out.write(le(body.size, 4)); out.write(body)
        return out.toByteArray()
    }

    @Test
    fun `16 kHz mono PCM is read, including negative samples and extra chunks`() {
        val s = shortArrayOf(0, 1000, -1000, Short.MAX_VALUE, Short.MIN_VALUE)
        assertArrayEquals(s, AlertAudio.pcmFromWav(wav(AlertAudio.SAMPLE_RATE, 1, 16, s)))
        assertArrayEquals(s, AlertAudio.pcmFromWav(wav(AlertAudio.SAMPLE_RATE, 1, 16, s, extraChunk = true)))
    }

    @Test
    fun `other formats are refused so they never play at the wrong speed`() {
        val s = shortArrayOf(1, 2)
        assertNull(AlertAudio.pcmFromWav(wav(22_050, 1, 16, s)))
        assertNull(AlertAudio.pcmFromWav(wav(AlertAudio.SAMPLE_RATE, 2, 16, s)))
        assertNull(AlertAudio.pcmFromWav("not a wav file at all, definitely not".toByteArray() + ByteArray(20)))
    }

    @Test
    fun `beep is short, soft-edged and within range`() {
        val b = AlertAudio.doubleBeep()
        assertTrue(b.size in 3_000..10_000) // ~0.35 s at 16 kHz
        assertEquals(0, b.first().toInt())
        assertTrue(b.maxOf { kotlin.math.abs(it.toInt()) } < Short.MAX_VALUE * 0.6)
    }

    @Test
    fun `shipped voice clips are in the format the player accepts`() {
        val dir = listOf(File("../../app/src/main/assets/voice"), File("app/src/main/assets/voice")).first { it.isDirectory }
        val clips = dir.listFiles { f -> f.name.endsWith(".wav") }!!
        assertEquals(31, clips.size)
        for (c in clips) assertTrue(c.name, (AlertAudio.pcmFromWav(c.readBytes())?.size ?: 0) > AlertAudio.SAMPLE_RATE)
    }
}
