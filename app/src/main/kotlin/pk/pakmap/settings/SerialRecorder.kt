package pk.pakmap.settings

import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.Locale

/**
 * Records what passes on the head unit's serial ports (the MCU link: ignition, reverse, lights,
 * steering keys, maybe vehicle speed), to decode the maker's protocol later on a PC.
 *
 * Read-only: it never writes to a port and never changes its settings (baud rate etc. stay as
 * the system configured them). While it listens, the head unit's own service may miss some
 * messages — run it parked, for a short time.
 */
internal class SerialRecorder(private val ports: List<File>) {

    class PortStats(val port: File) {
        @Volatile var bytes = 0L
        @Volatile var error: String? = null
        /** True once text NMEA sentences ("$GP…") are seen: that port is the GPS chip. */
        @Volatile var looksLikeGps = false
    }

    val stats = ports.map { PortStats(it) }

    /** Receives every timeline line as it happens (e.g. an [AppendLog] writing to USB). */
    @Volatile var onLine: ((String) -> Unit)? = null

    private val log = StringBuilder()
    private var startMs = 0L
    @Volatile private var running = false

    /**
     * Records until [stop] or [maxMs]; blocks the calling (background) thread.
     *
     * Each port gets its own reader thread waiting *inside* read(), so when the MCU sends a
     * message we compete for it immediately instead of polling (the head unit's own service
     * reads the same port; whoever is waiting gets the bytes). Reader threads are daemons:
     * one still blocked when time is up ends at the port's next byte, keeping nothing open
     * longer than that.
     */
    fun record(maxMs: Long) {
        startMs = System.currentTimeMillis()
        running = true
        val streams = stats.map { s ->
            runCatching { FileInputStream(s.port) as InputStream }
                .onFailure { s.error = it.message ?: it.javaClass.simpleName }
                .getOrNull()
        }
        stats.forEachIndexed { i, s ->
            val ins = streams[i] ?: return@forEachIndexed
            Thread({ readLoop(s, ins) }, "pakmap-serial-${s.port.name}").apply { isDaemon = true }.start()
        }
        try {
            while (running && System.currentTimeMillis() - startMs < maxMs) Thread.sleep(TICK_MS)
        } finally {
            running = false
        }
    }

    private fun readLoop(s: PortStats, ins: InputStream) {
        val buf = ByteArray(BUF)
        try {
            while (running) {
                val read = ins.read(buf)
                if (read < 0) break // end of a regular file (tests); a tty blocks instead
                if (read > 0 && running) {
                    s.bytes += read
                    append(s, buf, read)
                }
            }
        } catch (e: Exception) {
            if (running && s.error == null) s.error = e.message ?: e.javaClass.simpleName
        } finally {
            runCatching { ins.close() }
        }
    }

    fun stop() {
        running = false
    }

    /** A line the driver adds while recording ("REVERSE", "LIGHTS", …) to line up with the data. */
    fun mark(label: String) {
        emit(String.format(Locale.US, "%7.3f  ----- MARK: %s -----\n", elapsed(), label))
    }

    /** The full recording: header with per-port totals, then the timeline. */
    fun text(header: String): String = buildString {
        appendLine(header)
        appendLine(totals())
        appendLine()
        appendLine(COLUMNS)
        synchronized(log) { append(log) }
    }

    /** Per-port totals (also written at the end of a live log). */
    fun totals(): String = stats.joinToString("\n") { s ->
        "port ${s.port.path}: ${s.bytes} bytes" +
            (if (s.looksLikeGps) "  (NMEA text: GPS chip)" else "") +
            (s.error?.let { "  error: $it" } ?: "")
    }

    private fun append(s: PortStats, data: ByteArray, len: Int) {
        val text = String(data, 0, len, Charsets.ISO_8859_1)
        if (text.contains("\$GP") || text.contains("\$GN")) s.looksLikeGps = true
        val name = s.port.name
        var off = 0
        while (off < len) {
            val n = minOf(16, len - off)
            val hex = (0 until n).joinToString(" ") { "%02X".format(data[off + it]) }
            val ascii = (0 until n).map { data[off + it].toInt().toChar() }
                .joinToString("") { if (it in ' '..'~') it.toString() else "." }
            emit(String.format(Locale.US, "%7.3f  %-6s %-48s | %s\n", elapsed(), name, hex, ascii))
            off += n
        }
    }

    /** One timeline line: kept in memory and handed to [onLine] at once (live file). */
    private fun emit(line: String) {
        synchronized(log) {
            log.append(line)
            onLine?.invoke(line)
        }
    }

    private fun elapsed() = (System.currentTimeMillis() - startMs) / 1000.0

    companion object {
        private const val BUF = 4096
        private const val TICK_MS = 20L
        const val COLUMNS = "time(s)  port   hex bytes                                         | text"

        /** Serial ports this app may read (the report showed ttyS2 and ttyS5 on the CA9001). */
        fun readablePorts(): List<File> =
            (0..7).flatMap { listOf("ttyS$it", "ttyMT$it", "ttyHS$it") }
                .map { File("/dev/$it") }
                .filter { it.exists() && it.canRead() }
    }
}
