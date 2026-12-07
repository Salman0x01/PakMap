package pk.pakmap.core.settings

import android.content.Context
import android.content.SharedPreferences

/**
 * Persists [DriveSettings] in SharedPreferences. Values are range-checked on load, so a
 * corrupt or hand-edited preference can never break driving logic.
 */
class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(): DriveSettings {
        val d = DriveSettings()
        val l = d.limits
        return DriveSettings(
            overspeedAlert = bool("overspeed_alert", d.overspeedAlert),
            overspeedToleranceKmh = int("overspeed_tolerance", d.overspeedToleranceKmh, 0..30),
            beepSlowSec = int("beep_slow", d.beepSlowSec, 1..120),
            beepMidSec = int("beep_mid", d.beepMidSec, 1..120),
            beepFastSec = int("beep_fast", d.beepFastSec, 1..120),
            voiceRepeatSec = int("voice_repeat", d.voiceRepeatSec, 3..120),
            overspeedBeep = bool("overspeed_beep", d.overspeedBeep),
            overspeedVoice = bool("overspeed_voice", d.overspeedVoice),
            builtInVoice = bool("built_in_voice", d.builtInVoice),
            duckMusicForVoice = bool("duck_music", d.duckMusicForVoice),
            preferMapSpeedLimits = bool("prefer_map_limits", d.preferMapSpeedLimits),
            limits = SpeedLimitSettings(
                motorway = int("limit_motorway", l.motorway, LIMIT_RANGE),
                // Rev 2 lowered the national-highway default 100 -> 80 (Pakistani N-roads run
                // through towns). An untouched old default is moved; a value the driver chose stays.
                highway = int("limit_highway", l.highway, LIMIT_RANGE).let {
                    if (prefs.getInt(KEY_LIMITS_REV, 1) < LIMITS_REV && it == OLD_HIGHWAY_DEFAULT) l.highway else it
                },
                ramp = int("limit_ramp", l.ramp, LIMIT_RANGE),
                primary = int("limit_primary", l.primary, LIMIT_RANGE),
                secondary = int("limit_secondary", l.secondary, LIMIT_RANGE),
                local = int("limit_local", l.local, LIMIT_RANGE),
                residential = int("limit_residential", l.residential, LIMIT_RANGE),
                service = int("limit_service", l.service, LIMIT_RANGE),
                livingStreet = int("limit_living", l.livingStreet, LIMIT_RANGE),
            ),
            voiceGuidance = bool("voice_guidance", d.voiceGuidance),
            avoidTolls = bool("avoid_tolls", d.avoidTolls),
            avoidMotorways = bool("avoid_motorways", d.avoidMotorways),
            autoReroute = bool("auto_reroute", d.autoReroute),
            // Older installs stored only 3D on/off ("view_3d").
            mapView = if (prefs.contains("map_view")) enumValue("map_view", d.mapView)
            else if (bool("view_3d", true)) MapViewMode.CHASE_3D else MapViewMode.FLAT_2D,
            nightMode = enumValue("night_mode", d.nightMode),
            snapToRoad = bool("snap_to_road", d.snapToRoad),
            showMiniMap = bool("show_minimap", d.showMiniMap),
            mapSource = enumValue("map_source", d.mapSource),
            onlineCacheMb = int("online_cache_mb", d.onlineCacheMb, ONLINE_CACHE_RANGE_MB),
            buildings3d = bool("buildings_3d", d.buildings3d),
            textSize = enumValue("text_size", d.textSize),
            autoRecenterSec = int("auto_recenter", d.autoRecenterSec, 0..120),
            recenterAutoZoom = bool("recenter_auto_zoom", d.recenterAutoZoom),
            maxZoom = int("max_zoom", d.maxZoom, MAX_ZOOM_RANGE),
            phoneAppPackage = prefs.getString("phone_app", null)?.takeIf { it.isNotBlank() },
            highlightedPlaces = prefs.getStringSet("highlighted_places", null)?.toSet() ?: d.highlightedPlaces,
            recordTrips = bool("record_trips", d.recordTrips),
            autoStart = bool("auto_start", d.autoStart),
            autoStartOnWake = bool("auto_start_wake", d.autoStartOnWake),
            autoStartDelaySec = int("auto_start_delay", d.autoStartDelaySec, AUTO_START_DELAY_RANGE),
        )
    }

    fun save(s: DriveSettings) {
        prefs.edit()
            .putBoolean("overspeed_alert", s.overspeedAlert)
            .putInt("overspeed_tolerance", s.overspeedToleranceKmh)
            .putInt("beep_slow", s.beepSlowSec)
            .putInt("beep_mid", s.beepMidSec)
            .putInt("beep_fast", s.beepFastSec)
            .putInt("voice_repeat", s.voiceRepeatSec)
            .remove("overspeed_repeat")
            .putBoolean("overspeed_beep", s.overspeedBeep)
            .putBoolean("overspeed_voice", s.overspeedVoice)
            .putBoolean("built_in_voice", s.builtInVoice)
            .putBoolean("duck_music", s.duckMusicForVoice)
            .putBoolean("prefer_map_limits", s.preferMapSpeedLimits)
            .putInt(KEY_LIMITS_REV, LIMITS_REV)
            .putInt("limit_motorway", s.limits.motorway)
            .putInt("limit_highway", s.limits.highway)
            .putInt("limit_ramp", s.limits.ramp)
            .putInt("limit_primary", s.limits.primary)
            .putInt("limit_secondary", s.limits.secondary)
            .putInt("limit_local", s.limits.local)
            .putInt("limit_residential", s.limits.residential)
            .putInt("limit_service", s.limits.service)
            .putInt("limit_living", s.limits.livingStreet)
            .putBoolean("voice_guidance", s.voiceGuidance)
            .putBoolean("avoid_tolls", s.avoidTolls)
            .putBoolean("avoid_motorways", s.avoidMotorways)
            .putBoolean("auto_reroute", s.autoReroute)
            .putString("map_view", s.mapView.name)
            .remove("view_3d")
            .putString("night_mode", s.nightMode.name)
            .putBoolean("snap_to_road", s.snapToRoad)
            .putBoolean("show_minimap", s.showMiniMap)
            .putString("map_source", s.mapSource.name)
            .putInt("online_cache_mb", s.onlineCacheMb)
            .putBoolean("buildings_3d", s.buildings3d)
            .putString("text_size", s.textSize.name)
            .putInt("auto_recenter", s.autoRecenterSec)
            .putBoolean("recenter_auto_zoom", s.recenterAutoZoom)
            .putInt("max_zoom", s.maxZoom)
            .putString("phone_app", s.phoneAppPackage)
            .putStringSet("highlighted_places", s.highlightedPlaces)
            .putBoolean("record_trips", s.recordTrips)
            .putBoolean("auto_start", s.autoStart)
            .putBoolean("auto_start_wake", s.autoStartOnWake)
            .putInt("auto_start_delay", s.autoStartDelaySec)
            .apply()
    }

    /** Applies [change] to the current settings and saves the result. */
    fun update(change: (DriveSettings) -> DriveSettings): DriveSettings =
        change(load()).also(::save)

    fun resetToDefaults() {
        prefs.edit().clear().apply()
    }

    private fun bool(key: String, def: Boolean) = prefs.getBoolean(key, def)

    private fun int(key: String, def: Int, range: IntRange): Int =
        prefs.getInt(key, def).takeIf { it in range } ?: def

    private inline fun <reified E : Enum<E>> enumValue(key: String, def: E): E =
        prefs.getString(key, null)?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: def

    private companion object {
        private const val KEY_LIMITS_REV = "limits_rev"
        private const val LIMITS_REV = 2
        private const val OLD_HIGHWAY_DEFAULT = 100
        const val FILE = "pakmap_settings"
        val LIMIT_RANGE = 10..160
        val ONLINE_CACHE_RANGE_MB = 50..4000
        val AUTO_START_DELAY_RANGE = 0..60
        val MAX_ZOOM_RANGE = 18..25
    }
}
