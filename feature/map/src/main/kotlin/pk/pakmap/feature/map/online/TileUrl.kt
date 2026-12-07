package pk.pakmap.feature.map.online

import org.json.JSONException
import org.json.JSONObject

/**
 * The online vector map: **OpenFreeMap** — free, no account or API key, no usage limits,
 * OpenStreetMap data refreshed about weekly, in the OpenMapTiles schema (roads, places, POIs,
 * building heights for 3D). Its TileJSON names the current data version, so reading it at
 * start gives the latest map.
 */
object OpenFreeMap {
    const val TILEJSON_URL = "https://tiles.openfreemap.org/planet"
}

/**
 * A vector-tile URL template split the way VTM's UrlTileSource wants it: [base] plus a tile
 * [path] with `{Z}/{X}/{Y}` placeholders.
 */
data class TileUrl(val base: String, val path: String) {

    /** The original `{z}/{x}/{y}` template (stored between runs). */
    val template: String get() = base + path.replace("{Z}", "{z}").replace("{X}", "{x}").replace("{Y}", "{y}")

    companion object {
        private const val HTTPS = "https://"
        private const val XYZ = "/{z}/{x}/{y}"

        /**
         * `https://host/planet/20261122/{z}/{x}/{y}.pbf` → base `https://host/planet/20261122`,
         * path `/{Z}/{X}/{Y}.pbf`. Null unless it is an https `{z}/{x}/{y}` template.
         */
        fun parse(template: String?): TileUrl? {
            val t = template?.trim() ?: return null
            if (!t.startsWith(HTTPS)) return null
            val i = t.indexOf(XYZ)
            if (i <= HTTPS.length) return null
            val path = t.substring(i).replace("{z}", "{Z}").replace("{x}", "{X}").replace("{y}", "{Y}")
            return TileUrl(t.substring(0, i), path)
        }

        /** The first usable template in a TileJSON document, or null. */
        fun fromTileJson(json: String): TileUrl? {
            val tiles = try {
                JSONObject(json).optJSONArray("tiles")
            } catch (e: JSONException) {
                null
            } ?: return null
            return (0 until tiles.length()).firstNotNullOfOrNull { parse(tiles.optString(it)) }
        }
    }
}
