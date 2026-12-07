package pk.pakmap.settings

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class AppendLogTest {

    @Test
    fun `lines are on disk before close, in every target`() {
        val a = File.createTempFile("usb", ".txt").apply { deleteOnExit() }
        val b = File.createTempFile("internal", ".txt").apply { deleteOnExit() }
        val log = AppendLog(listOf(a, b))
        log.line("header")
        log.line("  1.000  ttyS5  F0 0A 04 04 01")
        log.flush()
        // Readable while still recording (car switched off mid-way loses nothing flushed).
        assertEquals("header\n  1.000  ttyS5  F0 0A 04 04 01\n", a.readText())
        assertEquals(a.readText(), b.readText())
        log.close()
    }

    @Test
    fun `an unwritable target is skipped, the others still get everything`() {
        val ok = File.createTempFile("okfile", ".txt").apply { deleteOnExit() }
        val log = AppendLog(listOf(File("/no/such/dir/x.txt"), ok))
        log.line("line")
        log.close()
        assertEquals(listOf<File>(), log.files) // closed
        assertEquals("line\n", ok.readText())
    }

    @Test
    fun `two paths to the same file are written once`() {
        val dir = java.nio.file.Files.createTempDirectory("applog").toFile()
        val f = File(dir, "log.txt")
        val alias = File(File(dir, "sub/.."), "log.txt") // another path to the same file
        File(dir, "sub").mkdir()
        val log = AppendLog(listOf(f, alias))
        log.line("once")
        log.close()
        assertEquals("once\n", f.readText())
        dir.deleteRecursively()
    }

    @Test
    fun `identity decides what counts as the same file`() {
        val a = File.createTempFile("ida", ".txt").apply { deleteOnExit() }
        val b = File.createTempFile("idb", ".txt").apply { deleteOnExit() }
        val log = AppendLog(listOf(a, b)) { "same-device-same-inode" }
        log.line("x")
        log.close()
        assertEquals("x\n", a.readText())
        assertEquals("", b.readText())
    }
}
