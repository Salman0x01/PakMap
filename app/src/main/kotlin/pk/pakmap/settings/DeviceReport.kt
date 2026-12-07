package pk.pakmap.settings

import android.app.ActivityManager
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.usb.UsbManager
import android.location.LocationManager
import android.media.AudioManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.util.DisplayMetrics
import android.view.InputDevice
import android.view.WindowManager
import java.io.File
import java.net.NetworkInterface

/**
 * Everything worth knowing about the head unit, as plain text: hardware, Android build, memory,
 * storage, display, sensors, GPS, cameras, USB, Bluetooth, audio, inputs, network, vendor apps
 * and all system properties. Read-only: it changes nothing on the unit.
 * Sections never throw: anything the unit refuses to tell is reported as such.
 */
internal object DeviceReport {

    fun build(context: Context): String = buildString {
        section("Device") {
            line("Manufacturer", Build.MANUFACTURER)
            line("Brand / model", "${Build.BRAND} / ${Build.MODEL}")
            line("Device / product", "${Build.DEVICE} / ${Build.PRODUCT}")
            line("Board / hardware", "${Build.BOARD} / ${Build.HARDWARE}")
            line("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), security patch ${Build.VERSION.SECURITY_PATCH}")
            line("Build", Build.DISPLAY)
            line("Fingerprint", Build.FINGERPRINT)
            line("Build type / tags", "${Build.TYPE} / ${Build.TAGS}")
            line("Bootloader / radio", "${Build.BOOTLOADER} / ${Build.getRadioVersion()}")
            @Suppress("DEPRECATION")
            line("CPU ABIs", Build.SUPPORTED_ABIS.joinToString())
            line("Kernel", readFile("/proc/version")?.trim())
        }
        section("CPU") {
            val cpu = readFile("/proc/cpuinfo").orEmpty().lines()
            line("Cores", Runtime.getRuntime().availableProcessors().toString())
            cpu.filter { it.startsWith("Hardware") || it.startsWith("model name") || it.startsWith("Processor") }
                .distinct().forEach { appendLine("  $it") }
            val maxFreq = readFile("/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq")?.trim()?.toLongOrNull()
            line("Max clock", maxFreq?.let { "${it / 1000} MHz" })
        }
        section("Memory") {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            line("Total RAM", mb(mi.totalMem))
            line("Free RAM now", mb(mi.availMem) + if (mi.lowMemory) "  (LOW)" else "")
            line("App memory class", "${am.memoryClass} MB (large ${am.largeMemoryClass} MB)")
            line("Low-RAM device", am.isLowRamDevice.toString())
            line("OpenGL ES", am.deviceConfigurationInfo.glEsVersion)
        }
        section("Storage") {
            stat("Internal", Environment.getDataDirectory())
            context.getExternalFilesDirs(null).filterNotNull().forEachIndexed { i, dir ->
                val root = dir.path.substringBefore("/Android/")
                stat(if (i == 0) "Shared ($root)" else "Removable ($root)", File(root))
            }
            readFile("/proc/mounts").orEmpty().lines()
                .filter { it.contains("/storage") || it.contains("/mnt/media_rw") || it.contains("vfat") || it.contains("fuse") }
                .forEach { appendLine("  mount: $it") }
        }
        section("Display") {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val dm = DisplayMetrics().also { wm.defaultDisplay.getRealMetrics(it) }
            line("Resolution", "${dm.widthPixels} x ${dm.heightPixels}")
            line("Density", "${dm.densityDpi} dpi (scale ${dm.density}), xdpi ${dm.xdpi}, ydpi ${dm.ydpi}")
            line("Refresh rate", "${wm.defaultDisplay.refreshRate} Hz")
        }
        section("GPS / location") {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            line("Providers", lm.allProviders.joinToString())
            line("GPS enabled", runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER).toString() }.getOrElse { "?" })
            line("GPS hardware", context.packageManager.hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS).toString())
        }
        section("Sensors") {
            val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            val all = sm.getSensorList(Sensor.TYPE_ALL)
            if (all.isEmpty()) appendLine("  none")
            all.forEach { appendLine("  ${it.name} — ${it.vendor} (type ${it.type})") }
        }
        section("Text-to-speech") {
            // Engines installed for speech (Pico, Google, vendor). None = PakMap's built-in voice is used.
            val engines = context.packageManager.queryIntentServices(
                android.content.Intent(android.speech.tts.TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0,
            ).map { it.serviceInfo.packageName }
            line("Engines", engines.ifEmpty { listOf("none (PakMap uses its own recorded voice)") }.joinToString())
            line("Default engine", android.provider.Settings.Secure.getString(context.contentResolver, "tts_default_synth") ?: "not set")
        }
        section("Cameras") {
            @Suppress("DEPRECATION")
            val n = runCatching { android.hardware.Camera.getNumberOfCameras() }.getOrDefault(-1)
            line("Camera ids (Camera1)", n.toString())
            line("Video nodes", File("/dev").listFiles { f -> f.name.startsWith("video") }?.joinToString { it.name } ?: "not visible")
        }
        section("USB devices") {
            val um = context.getSystemService(Context.USB_SERVICE) as UsbManager
            val devices = runCatching { um.deviceList.values.toList() }.getOrDefault(emptyList())
            if (devices.isEmpty()) appendLine("  none (or not visible)")
            devices.forEach {
                appendLine("  ${it.deviceName}  vendor=0x%04x product=0x%04x class=%d  %s %s"
                    .format(it.vendorId, it.productId, it.deviceClass, it.manufacturerName ?: "", it.productName ?: ""))
            }
            line("USB host support", context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST).toString())
        }
        section("Bluetooth") {
            val bt = BluetoothAdapter.getDefaultAdapter()
            line("Adapter", if (bt == null) "none" else "present, ${if (bt.isEnabled) "on" else "off"}")
            line("Bluetooth LE", context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE).toString())
        }
        section("Audio") {
            val au = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            for ((name, stream) in listOf("Music / voice guidance" to AudioManager.STREAM_MUSIC,
                "Alarm" to AudioManager.STREAM_ALARM, "Ring" to AudioManager.STREAM_RING,
                "Notification" to AudioManager.STREAM_NOTIFICATION)) {
                line(name, "${au.getStreamVolume(stream)} / ${au.getStreamMaxVolume(stream)}")
            }
            line("Output sample rate", au.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE))
        }
        section("Input devices (touch, keys, knobs)") {
            for (id in InputDevice.getDeviceIds()) {
                val dev = InputDevice.getDevice(id) ?: continue
                appendLine("  ${dev.name}  sources=0x%x".format(dev.sources))
            }
        }
        section("Network") {
            runCatching {
                NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().forEach { nif ->
                    val addrs = nif.inetAddresses.toList().joinToString { it.hostAddress ?: "" }
                    appendLine("  ${nif.name} ${if (nif.isUp) "up" else "down"} $addrs")
                }
            }.onFailure { appendLine("  unavailable: ${it.message}") }
        }
        section("Vehicle data (CAN bus / MCU) — engine, speed, fuel, doors, steering") {
            vehicleHints(context)
        }
        section("Features") {
            context.packageManager.systemAvailableFeatures.mapNotNull { it.name }.sorted().forEach { appendLine("  $it") }
        }
        section("Installed apps (vendor/system apps marked *)") {
            val pm = context.packageManager
            pm.getInstalledPackages(0).sortedBy { it.packageName }.forEach { p ->
                val sys = (p.applicationInfo?.flags ?: 0) and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0
                appendLine("  ${if (sys) "*" else " "} ${p.packageName}  ${p.versionName ?: ""}")
            }
        }
        section("System properties (getprop)") {
            append(runCatching {
                Runtime.getRuntime().exec(arrayOf("getprop")).inputStream.bufferedReader().readText()
            }.getOrElse { "  unavailable: ${it.message}\n" })
        }
    }

    /**
     * Head units get car data (speed, RPM, fuel, doors, steering angle, reverse gear) from a
     * CAN-bus decoder box via the unit's MCU, exposed only through the maker's own apps and
     * services. We can't read it blindly; this lists every trace of it so the next step can
     * target the right one.
     */
    private fun StringBuilder.vehicleHints(context: Context) {
        val pm = context.packageManager
        appendLine("  Apps that may handle car data:")
        pm.getInstalledPackages(android.content.pm.PackageManager.GET_SERVICES or android.content.pm.PackageManager.GET_PROVIDERS)
            .filter { p ->
                carRelated(p.packageName) ||
                    p.services.orEmpty().any { carRelated(it.name) } ||
                    p.providers.orEmpty().any { carRelated(it.authority ?: "") }
            }
            .sortedBy { it.packageName }
            .forEach { p ->
                appendLine("    ${p.packageName}")
                p.services.orEmpty().filter { carRelated(it.name) }.forEach { appendLine("      service ${it.name}${if (it.exported) " (open to apps)" else ""}") }
                p.providers.orEmpty().filter { carRelated(it.authority ?: "") }.forEach { appendLine("      provider content://${it.authority}${if (it.exported) " (open to apps)" else ""}") }
            }
        appendLine("  Serial / CAN device files (MCU link):")
        val devs = listOf("ttyS0", "ttyS1", "ttyS2", "ttyS3", "ttyS4", "ttyS5", "ttyMT0", "ttyMT1", "ttyMT2", "ttyMT3",
            "ttyUSB0", "ttyACM0", "can0", "can1", "mcu", "canbus", "car", "tw_mcu", "BT_UART")
            .map { File("/dev/$it") }.filter { it.exists() }
        if (devs.isEmpty()) appendLine("    none visible")
        devs.forEach { appendLine("    ${it.path}  readable=${it.canRead()}") }
        appendLine("  Network CAN interfaces:")
        val can = runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().filter { it.name.startsWith("can") } }.getOrDefault(emptyList())
        if (can.isEmpty()) appendLine("    none")
        can.forEach { appendLine("    ${it.name}") }
        appendLine("  Vehicle-related system properties:")
        runCatching {
            Runtime.getRuntime().exec(arrayOf("getprop")).inputStream.bufferedReader().useLines { lines ->
                lines.filter { carRelated(it) }.toList()
            }
        }.getOrDefault(emptyList()).ifEmpty { listOf("none") }.forEach { appendLine("    $it") }
        appendLine("  Steering-wheel / car key input devices:")
        for (id in InputDevice.getDeviceIds()) {
            val dev = InputDevice.getDevice(id) ?: continue
            if (dev.sources and InputDevice.SOURCE_KEYBOARD == InputDevice.SOURCE_KEYBOARD && !dev.isVirtual) appendLine("    ${dev.name}")
        }
    }

    /** Whole words only ("CanBusService", "com.xyz.mcu", "persist.car.rpm"), not "alerts"/"contacts". */
    internal fun carRelated(name: String): Boolean =
        name.split(Regex("[^A-Za-z0-9]+|(?<=[a-z])(?=[A-Z])")).any { it.lowercase() in CAR_WORDS }

    private val CAR_WORDS = setOf(
        "can", "canbus", "canbox", "mcu", "obd", "obd2", "vehicle", "carinfo", "cardata", "carservice",
        "carsetting", "engine", "rpm", "fuel", "steer", "steering", "radar", "backcar", "reverse", "speedo",
        "hiworld", "raise", "xinpu", "fyt", "microntek", "coagent", "faurecia", "sinosmart", "autochips", "tw",
    )

    private inline fun StringBuilder.section(title: String, body: StringBuilder.() -> Unit) {
        appendLine("==== $title ====")
        runCatching { body() }.onFailure { appendLine("  (could not read: ${it.javaClass.simpleName} ${it.message})") }
        appendLine()
    }

    private fun StringBuilder.line(label: String, value: String?) {
        appendLine("  %-22s %s".format(label, value ?: "?"))
    }

    private fun StringBuilder.stat(label: String, dir: File) {
        runCatching {
            val s = StatFs(dir.path)
            line(label, "${mb(s.availableBytes)} free of ${mb(s.totalBytes)}")
        }.onFailure { line(label, "unavailable") }
    }

    private fun mb(bytes: Long) = "%,d MB".format(bytes / (1024 * 1024))

    private fun readFile(path: String): String? = runCatching { File(path).readText() }.getOrNull()
}
