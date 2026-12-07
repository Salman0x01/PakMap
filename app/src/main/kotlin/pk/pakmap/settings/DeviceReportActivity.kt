package pk.pakmap.settings

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import pk.pakmap.R
import pk.pakmap.core.storage.PakMapFiles
import java.io.File

/**
 * "Head unit report": everything about the infotainment unit on one scrollable screen
 * ([DeviceReport]), with a button to save it as a text file on the USB stick.
 */
class DeviceReportActivity : Activity() {

    private lateinit var text: TextView
    private lateinit var status: TextView
    private var report: String? = null
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_device_report)
        text = findViewById(R.id.report_text)
        status = findViewById(R.id.report_status)
        findViewById<View>(R.id.report_close).setOnClickListener { finish() }
        findViewById<View>(R.id.report_save).setOnClickListener { save() }
        text.setText(R.string.report_collecting)
        // Collecting (getprop, package list, /proc files) can take a second: off the UI thread.
        Thread({
            val r = runCatching { DeviceReport.build(applicationContext) }.getOrElse { "Report failed: $it" }
            main.post {
                if (isFinishing) return@post
                report = r
                text.text = r
            }
        }, "pakmap-report").start()
    }

    /** USB stick's PakMap folder if writable, else PakMap on internal storage, else the app folder. */
    private fun save() {
        val r = report ?: return
        status.text = PakMapFiles(this).writableUserFolders().firstNotNullOfOrNull { dir ->
            runCatching { File(dir, "head-unit-report.txt").apply { writeText(r) }.path }.getOrNull()
        }?.let { getString(R.string.report_saved, it) } ?: getString(R.string.report_save_failed, "no writable folder")
    }
}
