package pk.pakmap.core.settings

/**
 * Everything the driver can tune. Immutable; changes go through [SettingsStore].
 * Defaults are what a new install gets; ranges are enforced by [SettingsStore] on load.
 */
data class DriveSettings(
    // --- Speed alerts ---
    val overspeedAlert: Boolean = true,
    /** Warn only when this many km/h over the limit. */
    val overspeedToleranceKmh: Int = 5,
    /** Beep interval (s) while up to 10 km/h over the limit … */
    val beepSlowSec: Int = 10,
    /** … while 10–20 km/h over … */
    val beepMidSec: Int = 5,
    /** … and more than 20 km/h over. */
    val beepFastSec: Int = 2,
    /** Say "Speed limit X. Slow down!" every N seconds while too fast. */
    val voiceRepeatSec: Int = 5,
    val overspeedBeep: Boolean = true,
    val overspeedVoice: Boolean = true,
    /** Speak warnings with PakMap's recorded voice (works without a text-to-speech engine). */
    val builtInVoice: Boolean = true,
    /** Lower music/radio while the voice speaks. Off: on many head units the switch clicks. */
    val duckMusicForVoice: Boolean = false,
    /** Use limits signed in the map (OSM maxspeed) when available, else the defaults below. */
    val preferMapSpeedLimits: Boolean = true,
    val limits: SpeedLimitSettings = SpeedLimitSettings(),

    // --- Navigation ---
    val voiceGuidance: Boolean = true,
    val avoidTolls: Boolean = false,
    val avoidMotorways: Boolean = false,
    val autoReroute: Boolean = true,

    // --- Map ---
    val mapView: MapViewMode = MapViewMode.CHASE_3D,
    val nightMode: NightMode = NightMode.AUTO,
    val buildings3d: Boolean = true,
    val textSize: TextSize = TextSize.NORMAL,
    /** After panning the map, return to the car view after this many seconds of no touch (0 = off). */
    val autoRecenterSec: Int = 8,
    /** The ◎ button goes back to the automatic (speed-based) zoom; off keeps the driver's zoom. */
    val recenterAutoZoom: Boolean = true,
    /** Closest zoom level + / pinch can reach (21 ≈ a few houses, 23 ≈ one roof, 25 = engine maximum). */
    val maxZoom: Int = 23,
    /** Draw the car on the nearest matching road instead of the raw (often offset) GPS point. */
    val snapToRoad: Boolean = true,
    /** GTA-style radar map in the corner. */
    val showMiniMap: Boolean = true,
    /** Where the map comes from: offline files, the internet, or offline with internet as fallback. */
    val mapSource: MapSource = MapSource.AUTO,
    /** Disk space for downloaded online map tiles (MB); the oldest are dropped first. */
    val onlineCacheMb: Int = 500,
    /** Package of the phone-projection app (CarPlay / Android Auto adapter app) for the 📱 button. */
    val phoneAppPackage: String? = null,
    /** Place types highlighted on the map (ids of PoiFilter). */
    val highlightedPlaces: Set<String> = emptySet(),

    // --- Trips ---
    val recordTrips: Boolean = true,

    // --- Start-up ---
    /** Open PakMap by itself when the head unit boots (instead of pressing the navigation button). */
    val autoStart: Boolean = true,
    /** Also when the unit wakes from standby (ignition on): many head units sleep instead of rebooting. */
    val autoStartOnWake: Boolean = true,
    /** Seconds to wait first, so the unit's own start-up apps (Bluetooth, launcher) don't cover the map. */
    val autoStartDelaySec: Int = 4,
)

/** Default speed limits per road type (km/h), used when the map has no signed limit. */
data class SpeedLimitSettings(
    val motorway: Int = 120,
    val highway: Int = 80,
    val ramp: Int = 60,
    val primary: Int = 70,
    val secondary: Int = 60,
    val local: Int = 50,
    val residential: Int = 40,
    val service: Int = 30,
    val livingStreet: Int = 20,
)

/** Default camera: 3D behind the car, from the driver's seat, or flat 2D. */
enum class MapViewMode { CHASE_3D, COCKPIT, FLAT_2D }

enum class NightMode { AUTO, DAY, NIGHT }

/**
 * Map data source. [AUTO]: the offline map when one is installed, otherwise the online map.
 * [OFFLINE] never uses the internet; [ONLINE] always uses it (offline 3D buildings are still
 * drawn on top when installed, because the online data has few buildings in Pakistan).
 */
enum class MapSource { AUTO, OFFLINE, ONLINE }

/** Map label size; applied to the map renderer (takes effect on next app start). */
enum class TextSize(val scale: Float) {
    NORMAL(1.1f),
    LARGE(1.3f),
    EXTRA_LARGE(1.5f),
}
