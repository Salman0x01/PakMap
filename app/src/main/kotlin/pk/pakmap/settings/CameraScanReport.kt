package pk.pakmap.settings

import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import pk.pakmap.core.storage.PakMapFiles
import java.io.File
import java.io.FileOutputStream

/**
 * Collects what's needed to work out how a head unit wires its cameras (cabin / rear / AV):
 * one snapshot and the full hidden parameter list per camera id, the vendor camera config
 * files and camera-related system properties. Written to PakMap/camera-scan on the USB stick
 * when the app may write there, else on internal storage, so the driver can find or copy it.
 */
internal class CameraScanReport(context: Context) {

    /** USB stick's PakMap folder if writable, else PakMap on internal storage, else the app folder. */
    val dir: File = PakMapFiles(context).writableUserFolders()
        .map { File(it, "camera-scan") }
        .first { d -> d.deleteRecursively(); d.mkdirs() || d.isDirectory }

    private val summary = StringBuilder()

    fun header(text: String) {
        summary.appendLine(text)
    }

    /** Saves one preview frame as JPEG (NV21 only, the Camera1 default). */
    fun saveFrame(id: Int, data: ByteArray, format: Int, width: Int, height: Int): Boolean {
        if (format != ImageFormat.NV21 || data.size < width * height * 3 / 2) return false
        FileOutputStream(File(dir, "camera$id.jpg")).use { out ->
            YuvImage(data, format, width, height, null).compressToJpeg(Rect(0, 0, width, height), JPEG_QUALITY, out)
        }
        return true
    }

    /** All camera parameters, one per line (vendor keys reveal input/channel switches). */
    fun saveParams(id: Int, flattened: String) {
        File(dir, "camera$id-params.txt").writeText(flattened.split(';').sorted().joinToString("\n"))
    }

    fun result(id: Int, line: String) {
        summary.appendLine("camera $id: $line")
    }

    /** Writes summary.txt with vendor config files and camera-related properties appended. */
    fun finish(): File {
        summary.appendLine().appendLine("--- vendor camera config files ---")
        configFiles().forEach { f ->
            summary.appendLine("### ${f.path}")
            summary.appendLine(runCatching { f.readText().take(MAX_CONFIG_CHARS) }.getOrElse { "(unreadable: ${it.message})" })
        }
        summary.appendLine().appendLine("--- camera-related system properties ---")
        summary.appendLine(properties())
        return File(dir, "summary.txt").apply { writeText(summary.toString()) }
    }

    private fun configFiles(): List<File> {
        val names = Regex("camera|tvd|cvbs|avin|csi|video|reverse|backcar", RegexOption.IGNORE_CASE)
        return listOf("/system/etc", "/vendor/etc", "/system/vendor/etc")
            .flatMap { File(it).listFiles()?.toList().orEmpty() }
            .filter { it.isFile && names.containsMatchIn(it.name) && it.length() < MAX_CONFIG_BYTES }
            .sortedBy { it.path }
    }

    private fun properties(): String = runCatching {
        val keys = Regex("camera|tvd|cvbs|avin|csi|reverse|backcar|carback|rear|dvr", RegexOption.IGNORE_CASE)
        Runtime.getRuntime().exec(arrayOf("getprop")).inputStream.bufferedReader().useLines { lines ->
            lines.filter { keys.containsMatchIn(it) }.joinToString("\n")
        }
    }.getOrElse { "(getprop failed: ${it.message})" }

    private companion object {
        const val JPEG_QUALITY = 80
        const val MAX_CONFIG_BYTES = 256 * 1024L
        const val MAX_CONFIG_CHARS = 20_000
    }
}
