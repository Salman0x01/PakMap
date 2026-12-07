package pk.pakmap.feature.search

import pk.pakmap.core.location.LatLon
import kotlin.math.ln

/** Turns what the user typed into an FTS query, and ranks results. Pure logic, unit-tested. */
object SearchQuery {

    private val COORDINATES = Regex("""^\s*(-?\d{1,2}(?:\.\d+)?)\s*[, ]\s*(-?\d{1,3}(?:\.\d+)?)\s*$""")
    private val TOKEN = Regex("""[\p{L}\p{N}]+""")

    /** "31.5546, 74.3272" → coordinates (only plausible lat/lon). */
    fun parseCoordinates(text: String): LatLon? {
        val m = COORDINATES.matchEntire(text) ?: return null
        val lat = m.groupValues[1].toDoubleOrNull() ?: return null
        val lon = m.groupValues[2].toDoubleOrNull() ?: return null
        return if (lat in -90.0..90.0 && lon in -180.0..180.0) LatLon(lat, lon) else null
    }

    /**
     * "mall rd lah" → `mall* rd* lah*` (every word must match the start of a word in name,
     * category or area). Returns null when there is nothing searchable.
     * Only letters/digits survive, so user input can never inject FTS syntax.
     */
    fun toFts(text: String): String? {
        val tokens = TOKEN.findAll(text.lowercase()).map { it.value }.filter { it.isNotEmpty() }.take(MAX_TOKENS).toList()
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" ") { "$it*" }
    }

    /** Same as [toFts] but every word must match the place's *name* (FTS4 column filter). */
    fun toFtsNameOnly(text: String): String? =
        toFts(text)?.split(' ')?.joinToString(" ") { "name:$it" }

    /**
     * Orders matches: exact/prefix name matches and important places first,
     * nearby places strongly preferred (a "Mall Road" in your city beats one 300 km away).
     */
    /**
     * Result order the driver expects: **nearest first, then further away**.
     * 1. A city/town/area whose name is exactly the query ("Lahore", "Saddar") — that is what was meant.
     * 2. Places, shops, roads and areas whose *name* matches, nearest first.
     * 3. Places that only match by type or area ("hospital", "... Peshawar"), nearest first.
     * Without a position (no GPS yet) importance decides instead of distance.
     */
    fun rank(text: String, places: List<Place>, near: LatLon?): List<Place> {
        val q = text.trim().lowercase()
        fun tier(p: Place): Int {
            val name = p.name.lowercase()
            return when {
                name == q && p.kind in SETTLEMENTS -> 0
                q in name || name.split(' ').any { it.startsWith(q) } -> 1
                else -> 2
            }
        }
        val byTier = compareBy<Place> { tier(it) }
        return if (near != null) {
            places.sortedWith(byTier.thenBy { it.position.distanceTo(near) })
        } else {
            places.sortedWith(byTier.thenByDescending { it.rank })
        }
    }

    private val SETTLEMENTS = setOf("city", "town", "village", "suburb", "hamlet", "locality")

    private const val MAX_TOKENS = 6
}
