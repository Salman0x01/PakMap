package pk.pakmap.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SerialRecorderTest {

    private fun port(name: String, bytes: ByteArray) =
        File.createTempFile(name, ".tty").apply { writeBytes(bytes); deleteOnExit() }

    @Test
    fun `records every byte as hex with text and recognises a GPS port`() {
        val gps = port("gps", "\$GPGGA,123519,4807.038,N\r\n".toByteArray())
        val mcu = port("mcu", byteArrayOf(0xAA.toByte(), 0x55, 0x03, 0x10, 0x01, 0x00))
        val rec = SerialRecorder(listOf(gps, mcu))
        rec.record(maxMs = 300)
        val text = rec.text("header")

        assertEquals(gps.length(), rec.stats[0].bytes)
        assertEquals(6L, rec.stats[1].bytes)
        assertTrue(rec.stats[0].looksLikeGps)
        assertFalse(rec.stats[1].looksLikeGps)
        assertTrue(text, text.contains("AA 55 03 10 01 00"))
        assertTrue(text.contains("\$GPGGA"))
    }

    @Test
    fun `marks appear in the timeline and a missing port is reported, not fatal`() {
        val rec = SerialRecorder(listOf(File("/no/such/ttyS9")))
        rec.mark("REVERSE gear")
        rec.record(maxMs = 50)
        val text = rec.text("h")
        assertTrue(text.contains("MARK: REVERSE gear"))
        assertTrue(rec.stats[0].error != null)
    }
}
