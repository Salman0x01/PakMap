package pk.pakmap.settings

import java.io.File
import java.io.FileOutputStream

/**
 * A text log written to several files at once (USB stick + internal storage), appended line by
 * line and flushed as it goes, so nothing recorded is lost if the unit stops mid-way. A target
 * that fails (stick pulled out, read-only mount) is dropped; the others keep going.
 */
internal class AppendLog(
    files: List<File>,
    /**
     * Identifies the physical file behind a path, read after it is opened. Head units expose the
     * same storage under several paths (bind mounts, FUSE views), and opening one file twice
     * would write every line twice; a target whose identity was already seen is skipped.
     */
    identity: (File) -> String = { it.canonicalPath },
) {

    private val outs: MutableList<Pair<File, FileOutputStream>> = run {
        val seen = HashSet<String>()
        files.mapNotNull { f ->
            val out = runCatching { FileOutputStream(f, true) }.getOrNull() ?: return@mapNotNull null
            val id = runCatching { identity(f) }.getOrDefault(f.absolutePath)
            if (seen.add(id)) f to out else { runCatching { out.close() }; null }
        }.toMutableList()
    }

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
