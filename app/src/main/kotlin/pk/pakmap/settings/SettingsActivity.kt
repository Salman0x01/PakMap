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
import pk.pakmap.core.settings.MapSource
import pk.pakmap.core.settings.MapViewMode
import pk.pakmap.core.settings.NightMode
import pk.pakmap.core.settings.SettingsStore
import pk.pakmap.core.settings.TextSize

/**
 * Driver settings, grouped into tabs (rail on the left, the chosen group's rows on the right)
 * so any setting is two taps away. Every row is declared in [buildRows]; each change is saved
 * immediately and picked up by the drive screen on return.
 */
class SettingsActivity : Activity() {

    private lateinit var store: SettingsStore
    private lateinit var list: LinearLayout
    private lateinit var tabs: LinearLayout

    /** Setting groups, in rail order: [label] on the rail, [title] above the rows. */
    private enum class Tab(val title: Int, val label: Int = title) {
        ALERTS(R.string.set_section_alerts),
        LIMITS(R.string.set_section_limits, R.string.set_tab_limits),
        NAVIGATION(R.string.set_section_navigation),
        MAP(R.string.set_section_map),
        TRIPS(R.string.set_section_trips),
        HEAD_UNIT(R.string.set_section_head_unit),
        PHONE(R.string.set_section_phone),
    }

    private var tab = Tab.ALERTS
    private val density by lazy { resources.displayMetrics.density }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        store = SettingsStore(this)
        setContentView(R.layout.activity_settings)
        findViewById<View>(R.id.btn_settings_close).setOnClickListener { finish() }
        findViewById<View>(R.id.btn_settings_reset).setOnClickListener { confirmReset() }
        list = findViewById(R.id.settings_list)
        // Version in the title, so it is clear which build is installed in the car.
        @Suppress("DEPRECATION")
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull()
        if (version != null) findViewById<TextView>(R.id.settings_title).text = getString(R.string.settings_title_version, version)
        tabs = findViewById(R.id.settings_tabs)
        tab = savedInstanceState?.getString(KEY_TAB)?.let { name -> Tab.entries.firstOrNull { it.name == name } } ?: lastTab
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_TAB, tab.name)
    }

    private fun selectTab(t: Tab) {
        tab = t
        lastTab = t
        render()
        findViewById<View>(R.id.settings_scroll).scrollTo(0, 0)
    }

    private fun render() {
        renderTabs()
        list.removeAllViews()
        buildRows(store.load())
    }

    private fun renderTabs() {
        tabs.removeAllViews()
        for (t in Tab.entries) {
            val selected = t == tab
            tabs.addView(text(getString(t.label), 16f, if (selected) R.color.hud_text else R.color.hud_text_dim, bold = selected).apply {
                setBackgroundResource(if (selected) R.drawable.card_button_primary else R.drawable.card_button)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), 0, dp(10), 0)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { bottomMargin = dp(6) }
                setOnClickListener { if (!selected) selectTab(t) }
            })
        }
    }

    private fun update(change: (DriveSettings) -> DriveSettings) {
        store.update(change)
        render()
    }

    private fun buildRows(s: DriveSettings) {
        section(tab.title)
        when (tab) {
            Tab.ALERTS -> alertRows(s)
            Tab.LIMITS -> limitRows(s)
            Tab.NAVIGATION -> navigationRows(s)
            Tab.MAP -> mapRows(s)
            Tab.TRIPS -> toggle(R.string.set_record_trips, s.recordTrips) { v -> update { it.copy(recordTrips = v) } }
            Tab.HEAD_UNIT -> headUnitRows(s)
            Tab.PHONE -> phoneRows(s)
        }
    }

    private fun alertRows(s: DriveSettings) {
        toggle(R.string.set_overspeed, s.overspeedAlert) { v -> update { it.copy(overspeedAlert = v) } }
        stepper(R.string.set_tolerance, s.overspeedToleranceKmh, 0, 30, 1, "km/h") { v -> update { it.copy(overspeedToleranceKmh = v) } }
        toggle(R.string.set_overspeed_beep, s.overspeedBeep) { v -> update { it.copy(overspeedBeep = v) } }
        stepper(R.string.set_beep_slow, s.beepSlowSec, 1, 60, 1, "s") { v -> update { it.copy(beepSlowSec = v) } }
        stepper(R.string.set_beep_mid, s.beepMidSec, 1, 60, 1, "s") { v -> update { it.copy(beepMidSec = v) } }
        stepper(R.string.set_beep_fast, s.beepFastSec, 1, 60, 1, "s") { v -> update { it.copy(beepFastSec = v) } }
        toggle(R.string.set_overspeed_voice, s.overspeedVoice) { v -> update { it.copy(overspeedVoice = v) } }
        stepper(R.string.set_voice_repeat, s.voiceRepeatSec, 3, 60, 1, "s") { v -> update { it.copy(voiceRepeatSec = v) } }
        toggle(R.string.set_built_in_voice, s.builtInVoice) { v -> update { it.copy(builtInVoice = v) } }
        note(R.string.set_built_in_voice_hint)
        toggle(R.string.set_duck_music, s.duckMusicForVoice) { v -> update { it.copy(duckMusicForVoice = v) } }
        toggle(R.string.set_prefer_map_limits, s.preferMapSpeedLimits) { v -> update { it.copy(preferMapSpeedLimits = v) } }
    }

    private fun limitRows(s: DriveSettings) {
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
    }

    private fun navigationRows(s: DriveSettings) {
        toggle(R.string.set_voice_guidance, s.voiceGuidance) { v -> update { it.copy(voiceGuidance = v) } }
        toggle(R.string.set_auto_reroute, s.autoReroute) { v -> update { it.copy(autoReroute = v) } }
        toggle(R.string.set_avoid_tolls, s.avoidTolls) { v -> update { it.copy(avoidTolls = v) } }
        toggle(R.string.set_avoid_motorways, s.avoidMotorways) { v -> update { it.copy(avoidMotorways = v) } }
    }

    private fun mapRows(s: DriveSettings) {
        choice(R.string.set_map_source,
            listOf(R.string.set_map_source_auto, R.string.set_map_source_offline, R.string.set_map_source_online),
            s.mapSource.ordinal) { i -> update { it.copy(mapSource = MapSource.entries[i]) } }
        note(R.string.set_map_source_hint)
        if (s.mapSource != MapSource.OFFLINE) {
            stepper(R.string.set_online_cache, s.onlineCacheMb, 100, 2000, 100, "MB") { v -> update { it.copy(onlineCacheMb = v) } }
        }
        choice(R.string.set_view, listOf(R.string.set_view_3d, R.string.set_view_cockpit, R.string.set_view_2d), s.mapView.ordinal) { i ->
            update { it.copy(mapView = MapViewMode.entries[i]) }
        }
        choice(R.string.set_night, listOf(R.string.set_night_auto, R.string.set_night_day, R.string.set_night_night), s.nightMode.ordinal) { i ->
            update { it.copy(nightMode = NightMode.entries[i]) }
        }
        stepper(R.string.set_auto_recenter, s.autoRecenterSec, 0, 60, 2, "s") { v -> update { it.copy(autoRecenterSec = v) } }
        toggle(R.string.set_recenter_auto_zoom, s.recenterAutoZoom) { v -> update { it.copy(recenterAutoZoom = v) } }
        stepper(R.string.set_max_zoom, s.maxZoom, 18, 25, 1, "") { v -> update { it.copy(maxZoom = v) } }
        toggle(R.string.set_buildings, s.buildings3d) { v -> update { it.copy(buildings3d = v) } }
        toggle(R.string.set_snap_to_road, s.snapToRoad) { v -> update { it.copy(snapToRoad = v) } }
        toggle(R.string.set_minimap, s.showMiniMap) { v -> update { it.copy(showMiniMap = v) } }
        choice(R.string.set_text_size, listOf(R.string.set_text_normal, R.string.set_text_large, R.string.set_text_xl), s.textSize.ordinal) { i ->
            update { it.copy(textSize = TextSize.entries[i]) }
        }
    }

    private fun headUnitRows(s: DriveSettings) {
        toggle(R.string.set_auto_start, s.autoStart) { v -> update { it.copy(autoStart = v) } }
        if (s.autoStart) {
            toggle(R.string.set_auto_start_wake, s.autoStartOnWake) { v -> update { it.copy(autoStartOnWake = v) } }
            stepper(R.string.set_auto_start_delay, s.autoStartDelaySec, 0, 30, 1, "s") { v -> update { it.copy(autoStartDelaySec = v) } }
        }
        note(R.string.set_auto_start_hint)
        section(R.string.set_section_tools)
        row(R.string.set_device_report, text(getString(R.string.set_camera_check_go), 16f, R.color.route, bold = true))
            .setOnClickListener { startActivity(android.content.Intent(this, DeviceReportActivity::class.java)) }
        row(R.string.set_mcu_listen, text(getString(R.string.set_camera_check_go), 16f, R.color.route, bold = true))
            .setOnClickListener { startActivity(android.content.Intent(this, McuListenActivity::class.java)) }

        section(R.string.set_section_cameras)
        section(R.string.set_section_cameras)
        row(R.string.set_camera_check, text(getString(R.string.set_camera_check_go), 16f, R.color.route, bold = true))
            .setOnClickListener { startActivity(android.content.Intent(this, CameraCheckActivity::class.java)) }
    }

    private fun phoneRows(s: DriveSettings) {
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

    /** A short explanation under the row above. */
    private fun note(textRes: Int) {
        list.addView(text(getString(textRes), 14f, R.color.hud_text_dim).apply {
            setPadding(dp(16), dp(2), dp(16), dp(10))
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

    private companion object {
        const val KEY_TAB = "tab"

        /** The tab shown when Settings opens again (kept while the app runs). */
        var lastTab = Tab.ALERTS
    }
}
