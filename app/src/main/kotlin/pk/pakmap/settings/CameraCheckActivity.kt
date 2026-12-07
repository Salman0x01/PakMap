package pk.pakmap.settings

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Bundle
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import pk.pakmap.R
import java.io.File

/**
 * Diagnostic: which of the head unit's cameras (rear/reversing, front, cabin) can PakMap open?
 *
 * Many head units only show their cameras in the maker's own app, so before building dashcam,
 * cabin or road-view features we check on the real unit: every camera Android exposes gets a
 * button (like the original Camera app's left column) and a live preview, plus a text report
 * (Camera1 + Camera2 details and /dev/video nodes) the driver can photograph and send.
 *
 * Uses the old android.hardware.Camera API on purpose: on Android 6 head units it is the most
 * widely supported path (Camera2 is often "LEGACY" there anyway).
 */
@Suppress("DEPRECATION") // android.hardware.Camera: see class doc
class CameraCheckActivity : Activity(), SurfaceHolder.Callback {

    private lateinit var preview: SurfaceView
    private lateinit var buttons: LinearLayout
    private lateinit var status: TextView
    private lateinit var report: TextView

    private var camera: android.hardware.Camera? = null
    private var selected = -1
    private var rotation = 0
    private var mirrored = false
    private var surfaceReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_camera_check)
        preview = findViewById(R.id.camera_preview)
        buttons = findViewById(R.id.camera_buttons)
        status = findViewById(R.id.camera_status)
        report = findViewById(R.id.camera_report)
        preview.holder.addCallback(this)
        findViewById<View>(R.id.camera_close).setOnClickListener { finish() }
        findViewById<View>(R.id.camera_rotate).setOnClickListener {
            rotation = (rotation + 90) % 360
            applyOrientation()
        }
        findViewById<View>(R.id.camera_mirror).setOnClickListener {
            mirrored = !mirrored
            preview.scaleX = if (mirrored) -1f else 1f
        }
        findViewById<View>(R.id.camera_scan).setOnClickListener { scanAll() }
        findViewById<View>(R.id.camera_info).setOnClickListener {
            report.visibility = if (report.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
    }

    override fun onResume() {
        super.onResume()
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            status.setText(R.string.cam_permission)
            requestPermissions(arrayOf(Manifest.permission.CAMERA), REQ_CAMERA)
            return
        }
        start()
    }

    override fun onPause() {
        closeCamera()
        super.onPause()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (requestCode == REQ_CAMERA && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) start()
        else status.setText(R.string.cam_permission_denied)
    }

    private fun start() {
        val count = try {
            android.hardware.Camera.getNumberOfCameras()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Camera count failed", e)
            0
        }
        buildButtons(count)
        report.text = buildReport(count)
        if (count == 0) {
            status.setText(R.string.cam_none)
            return
        }
        open(if (selected in 0 until count) selected else 0)
    }

    /** One button per camera Android exposes, named by what it reports (we can't know the wiring). */
    private fun buildButtons(count: Int) {
        buttons.removeAllViews()
        for (id in 0 until count) {
            val b = layoutInflater.inflate(R.layout.item_camera_button, buttons, false) as TextView
            b.text = getString(R.string.cam_button, id, facingName(id))
            b.setOnClickListener { open(id) }
            buttons.addView(b)
        }
    }

    private fun open(id: Int) {
        closeCamera()
        selected = id
        for (i in 0 until buttons.childCount) buttons.getChildAt(i).isSelected = i == id
        camera = try {
            android.hardware.Camera.open(id)
        } catch (e: RuntimeException) {
            // Typical on head units: the maker's Camera/reverse app holds it, or it isn't exposed.
            Log.w(TAG, "Camera $id open failed", e)
            status.text = getString(R.string.cam_open_failed, id, e.message ?: e.javaClass.simpleName)
            return
        }
        // "Working" only once a real frame arrives: opening alone proves nothing on head units.
        status.text = getString(R.string.cam_opening, id, facingName(id))
        camera?.setErrorCallback { error, _ ->
            status.text = getString(R.string.cam_error, id, error)
        }
        applyOrientation()
        startPreview()
    }

    private fun startPreview() {
        val cam = camera ?: return
        if (!surfaceReady) return
        try {
            val params = cam.parameters
            // Largest preview that fits the screen width: sharp, but no heavier than needed.
            val maxW = resources.displayMetrics.widthPixels
            params.supportedPreviewSizes
                ?.filter { it.width <= maxW }
                ?.maxByOrNull { it.width * it.height }
                ?.let { params.setPreviewSize(it.width, it.height) }
            cam.parameters = params
            cam.setPreviewDisplay(preview.holder)
            val id = selected
            cam.setOneShotPreviewCallback { data, c ->
                status.removeCallbacks(noPicture)
                val p = c.parameters
                val size = p.previewSize
                status.text = getString(R.string.cam_open_ok, id, facingName(id)) + "  ·  ${size.width}×${size.height}"
                scan?.let { report ->
                    val saved = runCatching { report.saveFrame(id, data, p.previewFormat, size.width, size.height) }.getOrDefault(false)
                    report.saveParams(id, p.flatten())
                    report.result(id, "frames OK ${size.width}x${size.height}" + if (saved) ", snapshot saved" else ", snapshot not saved")
                    status.removeCallbacks(scanNext)
                    status.postDelayed(scanNext, SCAN_SETTLE_MS)
                }
            }
            cam.startPreview()
            status.removeCallbacks(noPicture)
            status.postDelayed(noPicture, NO_PICTURE_MS)
        } catch (e: Exception) {
            Log.w(TAG, "Preview failed", e)
            status.text = getString(R.string.cam_preview_failed, selected, e.message ?: e.javaClass.simpleName)
        }
    }

    private val noPicture = Runnable {
        status.text = getString(R.string.cam_no_frames, selected)
        scan?.let { report ->
            camera?.let { c -> runCatching { report.saveParams(selected, c.parameters.flatten()) } }
            report.result(selected, "opened, no frames within ${NO_PICTURE_MS / 1000} s")
            status.post(scanNext)
        }
    }

    // --- Scan all: every camera id in turn, results written to the USB stick ---------------

    private var scan: CameraScanReport? = null
    private var scanIds: List<Int> = emptyList()

    private fun scanAll() {
        val count = runCatching { android.hardware.Camera.getNumberOfCameras() }.getOrDefault(0)
        if (count == 0 || scan != null) return
        scan = CameraScanReport(this).apply { header(buildReport(count)) }
        scanIds = (0 until count).toList()
        status.post(scanNext)
    }

    private val scanNext: Runnable = Runnable {
        val report = scan ?: return@Runnable
        val next = scanIds.firstOrNull()
        if (next == null) {
            val file = runCatching { report.finish() }
            scan = null
            status.text = file.fold(
                { getString(R.string.cam_scan_done, it.parentFile?.path ?: "") },
                { getString(R.string.cam_scan_failed, it.message ?: "") },
            )
            return@Runnable
        }
        scanIds = scanIds.drop(1)
        open(next)
        if (camera == null) { // could not open: note it and move on
            report.result(next, status.text.toString())
            status.post(scanNext)
        }
    }

    private fun applyOrientation() {
        try {
            camera?.setDisplayOrientation(rotation)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Rotation failed", e)
        }
    }

    private fun closeCamera() {
        status.removeCallbacks(noPicture)
        camera?.let {
            try {
                it.stopPreview()
            } catch (_: RuntimeException) {
            }
            it.release()
        }
        camera = null
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        surfaceReady = true
        startPreview()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surfaceReady = false
        closeCamera()
    }

    private fun facingName(id: Int): String = try {
        val info = android.hardware.Camera.CameraInfo()
        android.hardware.Camera.getCameraInfo(id, info)
        if (info.facing == android.hardware.Camera.CameraInfo.CAMERA_FACING_FRONT) "front" else "back"
    } catch (e: RuntimeException) {
        "?"
    }

    /** Everything useful for deciding what we can build, as plain text to photograph. */
    private fun buildReport(count: Int): String = buildString {
        appendLine("Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})")
        appendLine("${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} / ${android.os.Build.HARDWARE}")
        appendLine("Camera1 cameras: $count")
        for (id in 0 until count) {
            try {
                val info = android.hardware.Camera.CameraInfo()
                android.hardware.Camera.getCameraInfo(id, info)
                appendLine("  #$id ${facingName(id)} orientation=${info.orientation}")
            } catch (e: RuntimeException) {
                appendLine("  #$id info failed: ${e.message}")
            }
        }
        try {
            val cm = getSystemService(CAMERA_SERVICE) as CameraManager
            val ids = cm.cameraIdList
            appendLine("Camera2 ids: ${ids.joinToString().ifEmpty { "none" }}")
            for (id in ids) {
                val c = cm.getCameraCharacteristics(id)
                val level = when (c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "legacy"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "limited"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "full"
                    else -> "other"
                }
                val facing = when (c.get(CameraCharacteristics.LENS_FACING)) {
                    CameraCharacteristics.LENS_FACING_FRONT -> "front"
                    CameraCharacteristics.LENS_FACING_BACK -> "back"
                    else -> "external"
                }
                appendLine("  id $id $facing $level")
            }
        } catch (e: Exception) {
            appendLine("Camera2: ${e.javaClass.simpleName} ${e.message}")
        }
        val nodes = File("/dev").listFiles { f -> f.name.startsWith("video") }?.map { it.name }?.sorted().orEmpty()
        appendLine("/dev/video nodes: ${nodes.joinToString().ifEmpty { "none visible" }}")
    }

    private companion object {
        const val TAG = "PakMap"
        const val REQ_CAMERA = 7
        const val NO_PICTURE_MS = 4_000L
        /** Let each camera show its picture briefly during a scan (the driver can watch). */
        const val SCAN_SETTLE_MS = 1_500L
    }
}
