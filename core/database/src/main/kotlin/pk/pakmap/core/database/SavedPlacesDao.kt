package pk.pakmap.core.database

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase

/** A place the user saved: Home, Work or a favourite. */
data class SavedPlace(
    val id: Long,
    val kind: Kind,
    val name: String,
    val lat: Double,
    val lon: Double,
) {
    enum class Kind(val key: String) { HOME("home"), WORK("work"), FAVOURITE("fav") }
}

/** Blocking access to saved places; small table, safe to call from the main thread sparingly. */
class SavedPlacesDao(private val db: PakMapDatabase) {

    fun all(): List<SavedPlace> =
        db.readableDatabase.query("saved_places", COLUMNS, null, null, null, null, "kind, name").use { c ->
            buildList {
                while (c.moveToNext()) {
                    val kind = SavedPlace.Kind.entries.firstOrNull { it.key == c.getString(1) } ?: continue
                    add(SavedPlace(c.getLong(0), kind, c.getString(2), c.getDouble(3), c.getDouble(4)))
                }
            }
        }

    fun get(kind: SavedPlace.Kind): SavedPlace? = all().firstOrNull { it.kind == kind }

    /** Saves a place; Home/Work replace the previous one. */
    fun save(kind: SavedPlace.Kind, name: String, lat: Double, lon: Double) {
        val values = ContentValues().apply {
            put("kind", kind.key)
            put("name", name)
            put("lat", lat)
            put("lon", lon)
            put("created_at", System.currentTimeMillis())
        }
        val w = db.writableDatabase
        if (kind == SavedPlace.Kind.FAVOURITE) {
            w.insertOrThrow("saved_places", null, values)
        } else {
            w.insertWithOnConflict("saved_places", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun delete(id: Long) {
        db.writableDatabase.delete("saved_places", "id = ?", arrayOf(id.toString()))
    }

    private companion object {
        val COLUMNS = arrayOf("id", "kind", "name", "lat", "lon")
    }
}
