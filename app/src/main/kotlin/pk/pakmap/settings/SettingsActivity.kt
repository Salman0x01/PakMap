package pk.pakmap.settings

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import pk.pakmap.R
import pk.pakmap.core.settings.DriveSettings
import pk.pakmap.core.settings.MapViewMode
import pk.pakmap.core.settings.NightMode
import pk.pakmap.core.settings.SettingsStore
import pk.pakmap.core.settings.TextSize

/**
 * All driver settings on one scrollable, car-friendly screen. Every row is declared in
 * [buildRows]; each change is saved immediately and picked up by the drive screen on return.
 */
class SettingsActivity : Activity() {

    private lateinit var store: SettingsStore
    private lateinit var list: LinearLayout
    private val density by lazy { resources.displayMetrics.density }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        store = SettingsStore(this)
        setContentView(R.layout.activity_settings)
        findViewById<View>(R.id.btn_settings_close).setOnClickListener { finish() }
        findViewById<View>(R.id.btn_settings_reset).setOnClickListener { confirmReset() }
        list = findViewById(R.id.settings_list)
        render()
    }

    private fun render() {
        list.removeAllViews()
        buildRows(store.load())
    }

    private fun update(change: (DriveSettings) -> DriveSettings) {
        store.update(change)
        render()
    }

    private fun buildRows(s: DriveSettings) {
        section(R.string.set_section_alerts)
        toggle(R.string.set_overspeed, s.overspeedAlert) { v -> update { it.copy(overspeedAlert = v) } }
        stepper(R.string.set_tolerance, s.overspeedToleranceKmh, 0, 30, 1, "km/h") { v -> update { it.copy(overspeedToleranceKmh = v) } }
        toggle(R.string.set_overspeed_beep, s.overspeedBeep) { v -> update { it.copy(overspeedBeep = v) } }
        stepper(R.string.set_beep_slow, s.beepSlowSec, 1, 60, 1, "s") { v -> update { it.copy(beepSlowSec = v) } }
        stepper(R.string.set_beep_mid, s.beepMidSec, 1, 60, 1, "s") { v -> update { it.copy(beepMidSec = v) } }
        stepper(R.string.set_beep_fast, s.beepFastSec, 1, 60, 1, "s") { v -> update { it.copy(beepFastSec = v) } }
        toggle(R.string.set_overspeed_voice, s.overspeedVoice) { v -> update { it.copy(overspeedVoice = v) } }
        stepper(R.string.set_voice_repeat, s.voiceRepeatSec, 3, 60, 1, "s") { v -> update { it.copy(voiceRepeatSec = v) } }
        toggle(R.string.set_prefer_map_limits, s.preferMapSpeedLimits) { v -> update { it.copy(preferMapSpeedLimits = v) } }

        section(R.string.set_section_limits)
        val l = s.limits
        limit(R.string.set_limit_motorway, l.motorway) { v -> update { it.copy(limits = it.limits.copy(motorway = v)) } }
        limit(R.string.set_limit_highway, l.highway) { v -> update { it.copy(limits = it.limits.copy(highway = v)) } }
        limit(R.string.set_limit_ramp, l.ramp) { v -> update { it.copy(limits = it.limits.copy(ramp = v)) } }
        limit(R.string.set_limit_primary, l.primary) { v -> update { it.copy(limits = it.limits.copy(primary = v)) } }
        limit(R.string.set_limit_secondary, l.secondary) { v -> update { it.copy(limits = it.limits.copy(secondary = v)) } }
        limit(R.string.set_limit_local, l.local) { v -> update { it.copy(limits = it.limits.copy(local = v)) } }
        limit(R.string.set_limit_residential, l.residential) { v -> update { it.copy(limits = it.limits.copy(residential = v)) } }
        limit(R.string.set_limit_service, l.service) { v -> update { it.copy(limits = it.limits.copy(service = v)) } }
        limit(R.string.set_limit_living, l.livingStreet) { v -> update { it.copy(limits = it.limits.copy(livingStreet = v)) } }

        section(R.string.set_section_navigation)
        toggle(R.string.set_voice_guidance, s.voiceGuidance) { v -> update { it.copy(voiceGuidance = v) } }
        toggle(R.string.set_auto_reroute, s.autoReroute) { v -> update { it.copy(autoReroute = v) } }
        toggle(R.string.set_avoid_tolls, s.avoidTolls) { v -> update { it.copy(avoidTolls = v) } }
        toggle(R.string.set_avoid_motorways, s.avoidMotorways) { v -> update { it.copy(avoidMotorways = v) } }

        section(R.string.set_section_map)
        choice(R.string.set_view, listOf(R.string.set_view_3d, R.string.set_view_cockpit, R.string.set_view_2d), s.mapView.ordinal) { i ->
            update { it.copy(mapView = MapViewMode.entries[i]) }
        }
        choice(R.string.set_night, listOf(R.string.set_night_auto, R.string.set_night_day, R.string.set_night_night), s.nightMode.ordinal) { i ->
            update { it.copy(nightMode = NightMode.entries[i]) }
        }
        stepper(R.string.set_auto_recenter, s.autoRecenterSec, 0, 60, 2, "s") { v -> update { it.copy(autoRecenterSec = v) } }
        toggle(R.string.set_buildings, s.buildings3d) { v -> update { it.copy(buildings3d = v) } }
        toggle(R.string.set_snap_to_road, s.snapToRoad) { v -> update { it.copy(snapToRoad = v) } }
        toggle(R.string.set_minimap, s.showMiniMap) { v -> update { it.copy(showMiniMap = v) } }
        choice(R.string.set_text_size, listOf(R.string.set_text_normal, R.string.set_text_large, R.string.set_text_xl), s.textSize.ordinal) { i ->
            update { it.copy(textSize = TextSize.entries[i]) }
        }

        section(R.string.set_section_trips)
        toggle(R.string.set_record_trips, s.recordTrips) { v -> update { it.copy(recordTrips = v) } }

        section(R.string.set_section_head_unit)
        row(R.string.set_device_report, text(getString(R.string.set_camera_check_go), 16f, R.color.route, bold = true))
            .setOnClickListener { startActivity(android.content.Intent(this, DeviceReportActivity::class.java)) }
        row(R.string.set_mcu_listen, text(getString(R.string.set_camera_check_go), 16f, R.color.route, bold = true))
            .setOnClickListener { startActivity(android.content.Intent(this, McuListenActivity::class.java)) }

        section(R.string.set_section_cameras)
        row(R.string.set_camera_check, text(getString(R.string.set_camera_check_go), 16f, R.color.route, bold = true))
            .setOnClickListener { startActivity(android.content.Intent(this, CameraCheckActivity::class.java)) }

        section(R.string.set_section_phone)
        val appLabel = s.phoneAppPackage?.let { PhoneApps.label(this, it) } ?: getString(R.string.set_phone_none)
        val value = text(appLabel, 16f, R.color.route, bold = true)
        row(R.string.set_phone_app, value).setOnClickListener { pickPhoneApp(s.phoneAppPackage) }
    }

    /** Lists the apps installed on the head unit so the driver can pick their CarPlay/phone app. */
    private fun pickPhoneApp(current: String?) {
        val apps = PhoneApps.launchable(this)
        val labels = listOf(getString(R.string.set_phone_none)) + apps.map { it.label }
        val checked = apps.indexOfFirst { it.packageName == current } + 1
        AlertDialog.Builder(this)
            .setTitle(R.string.set_phone_app)
            .setSingleChoiceItems(labels.toTypedArray(), checked) { dialog, which ->
                val pkg = if (which == 0) null else apps[which - 1].packageName
                update { it.copy(phoneAppPackage = pkg) }
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // --- Row builders -------------------------------------------------------------

    private fun section(title: Int) {
        list.addView(text(getString(title), 14f, R.color.route, bold = true).apply {
            setPadding(dp(4), dp(22), dp(4), dp(6))
            isAllCaps = true
        })
    }

    private fun toggle(label: Int, value: Boolean, onChange: (Boolean) -> Unit) {
        val state = text(getString(if (value) R.string.set_on else R.string.set_off), 16f,
            if (value) R.color.speed_ok else R.color.hud_text_dim, bold = true)
        row(label, state).setOnClickListener { onChange(!value) }
    }

    private fun stepper(label: Int, value: Int, min: Int, max: Int, step: Int, unit: String, onChange: (Int) -> Unit) {
        val box = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        box.addView(button("−") { if (value - step >= min) onChange(value - step) })
        box.addView(text("$value $unit", 17f, R.color.hud_text, bold = true).apply {
            gravity = Gravity.CENTER
            minWidth = dp(96)
        })
        box.addView(button("+") { if (value + step <= max) onChange(value + step) })
        row(label, box)
    }

    private fun limit(label: Int, value: Int, onChange: (Int) -> Unit) =
        stepper(label, value, 10, 160, 5, "km/h", onChange)

    private fun choice(label: Int, options: List<Int>, selected: Int, onChange: (Int) -> Unit) {
        val box = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        options.forEachIndexed { i, opt ->
            box.addView(text(getString(opt), 15f, if (i == selected) R.color.hud_text else R.color.hud_text_dim, bold = i == selected).apply {
                setBackgroundResource(if (i == selected) R.drawable.card_button_primary else R.drawable.card_button)
                gravity = Gravity.CENTER
                minWidth = dp(76)
                setPadding(dp(14), 0, dp(14), 0)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)).apply { marginStart = dp(6) }
                setOnClickListener { if (i != selected) onChange(i) }
            })
        }
        row(label, box)
    }

    private fun row(label: Int, control: View): View {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(58)
            setPadding(dp(16), dp(6), dp(12), dp(6))
            setBackgroundResource(R.drawable.list_item)
        }
        row.addView(text(getString(label), 17f, R.color.hud_text).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(control)
        list.addView(row)
        list.addView(View(this).apply {
            setBackgroundColor(0x22FFFFFF)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
        })
        return row
    }

    private fun button(label: String, onClick: () -> Unit) = text(label, 22f, R.color.hud_text, bold = true).apply {
        setBackgroundResource(R.drawable.card_button)
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(42))
        setOnClickListener { onClick() }
    }

    private fun text(s: String, sizeSp: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(getColor(color))
        typeface = Typeface.create("sans-serif-condensed", if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun confirmReset() {
        AlertDialog.Builder(this)
            .setTitle(R.string.set_reset_title)
            .setMessage(R.string.set_reset_body)
            .setPositiveButton(R.string.set_reset) { _, _ -> store.resetToDefaults(); render() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun dp(v: Int) = (v * density).toInt()
}
