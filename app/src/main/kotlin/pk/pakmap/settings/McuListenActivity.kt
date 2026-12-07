package pk.pakmap.settings

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import pk.pakmap.R
import pk.pakmap.core.storage.PakMapFiles
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * "Listen to MCU": records the head unit's serial ports for [DURATION_MS] while the driver
 * shifts into reverse, switches lights, presses steering keys and taps the matching MARK
 * button. The file goes to the PakMap folder for decoding on a PC. Read-only (see [SerialRecorder]).
 */
class McuListenActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var startButton: TextView
    private val main = Handler(Looper.getMainLooper())
    private var recorder: SerialRecorder? = null
    private var startedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_mcu_listen)
        status = findViewById(R.id.mcu_status)
        startButton = findViewById(R.id.mcu_start)
        findViewById<View>(R.id.mcu_close).setOnClickListener { finish() }
        startButton.setOnClickListener { if (recorder == null) start() else recorder?.stop() }
        mapOf(
            R.id.mcu_mark_p to "gear P",
            R.id.mcu_mark_r to "gear R",
            R.id.mcu_mark_n to "gear N",
            R.id.mcu_mark_d to "gear D",
            R.id.mcu_mark_lights to "LIGHTS switched",
            R.id.mcu_mark_button to "STEERING button",
        ).forEach { (id, label) -> findViewById<View>(id).setOnClickListener { recorder?.mark(label) } }
        val ports = SerialRecorder.readablePorts()
        status.text = if (ports.isEmpty()) getString(R.string.mcu_no_ports)
        else getString(R.string.mcu_ready, ports.joinToString { it.path }, DURATION_MS / 1000)
        startButton.isEnabled = ports.isNotEmpty()
    }

    override fun onDestroy() {
        recorder?.stop()
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun start() {
        val rec = SerialRecorder(SerialRecorder.readablePorts())
        val log = openLog()
        recorder = rec
        liveLog = log
        rec.onLine = { log.line(it) } // every line hits the files as it happens
        startedAt = System.currentTimeMillis()
        startButton.setText(R.string.mcu_stop)
        main.post(tick)
        Thread({
            rec.record(DURATION_MS)
            log.line("")
            log.line("---- end ----")
            log.line(rec.totals())
            val files = log.files
            log.close()
            main.post { finished(rec, files) }
        }, "pakmap-mcu").start()
    }

    private var liveLog: AppendLog? = null

    /**
     * The live log goes to the USB stick (if the app can write there) AND internal storage, so a
     * copy exists even when the stick refuses writes; header first, then lines as they come.
     */
    private fun openLog(): AppendLog {
        val files = PakMapFiles(this)
        val folders = files.writableUserFolders()
        val targets = (folders.filter { files.isRemovable(it) }.take(1) + folders.filterNot { files.isRemovable(it) }.take(1))
            .ifEmpty { folders.take(1) }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        return AppendLog(targets.map { File(it, "mcu-listen-$stamp.txt") }).apply {
            line("PakMap MCU listen  ${Date()}")
            line("${Build.MANUFACTURER} ${Build.MODEL} (${Build.HARDWARE}), Android ${Build.VERSION.RELEASE}")
            line("ports: " + SerialRecorder.readablePorts().joinToString { it.path })
            line("")
            line(SerialRecorder.COLUMNS)
            flush()
        }
    }

    private val tick: Runnable = object : Runnable {
        override fun run() {
            val rec = recorder ?: return
            liveLog?.flush()
            val left = (DURATION_MS - (System.currentTimeMillis() - startedAt)).coerceAtLeast(0) / 1000
            status.text = getString(R.string.mcu_recording, left) + "\n" +
                rec.stats.joinToString("\n") { "${it.port.name}: ${it.bytes} bytes" + (it.error?.let { e -> "  ($e)" } ?: "") } +
                "\n" + liveLog?.files.orEmpty().joinToString("\n") { getString(R.string.mcu_writing, it.path) }
            main.postDelayed(this, TICK_MS)
        }
    }

    private fun finished(rec: SerialRecorder, files: List<File>) {
        main.removeCallbacks(tick)
        recorder = null
        liveLog = null
        startButton.setText(R.string.mcu_start)
        val totals = rec.stats.joinToString("\n") { s ->
            "${s.port.name}: ${s.bytes} bytes" + (if (s.looksLikeGps) " (GPS)" else "") + (s.error?.let { "  ($it)" } ?: "")
        }
        status.text = if (files.isEmpty()) {
            getString(R.string.report_save_failed, "no writable folder")
        } else {
            files.joinToString("\n") { getString(R.string.mcu_saved, it.path) } + "\n" + totals
        }
    }

    private companion object {
        const val DURATION_MS = 60_000L
        /** Screen update and flush-to-drive interval. */
        const val TICK_MS = 1_000L
    }
}
