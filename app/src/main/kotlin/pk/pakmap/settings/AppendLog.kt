package pk.pakmap.settings

import java.io.File
import java.io.FileOutputStream

/**
 * A text log written to several files at once (USB stick + internal storage), appended line by
 * line and flushed as it goes, so nothing recorded is lost if the unit stops mid-way. A target
 * that fails (stick pulled out, read-only mount) is dropped; the others keep going.
 */
internal class AppendLog(files: List<File>) {

    private val outs = files.mapNotNull { f ->
        runCatching { f to FileOutputStream(f, true) }.getOrNull()
    }.toMutableList()

    /** Files still being written. */
    val files: List<File> get() = synchronized(outs) { outs.map { it.first } }

    fun line(text: String) {
        val bytes = (if (text.endsWith("\n")) text else text + "\n").toByteArray(Charsets.UTF_8)
        synchronized(outs) {
            outs.removeAll { (_, out) -> runCatching { out.write(bytes) }.isFailure }
        }
    }

    /** Pushes buffered lines to the drive (call every second or so). */
    fun flush() {
        synchronized(outs) {
            outs.removeAll { (_, out) -> runCatching { out.flush(); out.fd.sync() }.isFailure }
        }
    }

    fun close() {
        flush()
        synchronized(outs) {
            outs.forEach { (_, out) -> runCatching { out.close() } }
            outs.clear()
        }
    }
}
