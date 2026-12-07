package pk.pakmap

import android.content.Context

/** App state that isn't a user setting (see SettingsStore for those). */
internal class Prefs(context: Context) {

    private val sp = context.getSharedPreferences("pakmap", Context.MODE_PRIVATE)

    /** Last known position, so the map opens where the car is instead of the middle of Pakistan. */
    fun lastPosition(): Pair<Double, Double> =
        Double.fromBits(sp.getLong(KEY_LAT, DEFAULT_LAT.toRawBits())) to
            Double.fromBits(sp.getLong(KEY_LON, DEFAULT_LON.toRawBits()))

    fun saveLastPosition(lat: Double, lon: Double) {
        sp.edit().putLong(KEY_LAT, lat.toRawBits()).putLong(KEY_LON, lon.toRawBits()).apply()
    }

    /** Direction the car pointed when the app last stopped (null if never known). */
    fun lastHeading(): Float? =
        if (sp.contains(KEY_HEADING)) sp.getFloat(KEY_HEADING, 0f) else null

    fun saveLastHeading(deg: Float?) {
        if (deg != null) sp.edit().putFloat(KEY_HEADING, deg).apply()
    }

    /** Online map tile address from the last successful check (null: never online). */
    fun onlineTileUrl(): String? = sp.getString(KEY_ONLINE_TILES, null)

    fun saveOnlineTileUrl(template: String) {
        sp.edit().putString(KEY_ONLINE_TILES, template).apply()
    }

    private companion object {
        const val KEY_ONLINE_TILES = "online_tile_url"
        const val KEY_HEADING = "last_heading"
        const val KEY_LAT = "last_lat"
        const val KEY_LON = "last_lon"

        // Lahore
        const val DEFAULT_LAT = 31.5546
        const val DEFAULT_LON = 74.3572
    }
}
