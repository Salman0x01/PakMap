package pk.pakmap.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * The app's single on-device database (pins, trips, settings live here as phases add them).
 * WAL journal + short transactions keep it safe when the panel loses power mid-write.
 */
class PakMapDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, NAME, null, VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.enableWriteAheadLogging()
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE trips (
                id              INTEGER PRIMARY KEY,
                started_at      INTEGER NOT NULL,
                ended_at        INTEGER,
                distance_m      REAL    NOT NULL DEFAULT 0,
                moving_time_s   INTEGER NOT NULL DEFAULT 0,
                max_speed_kmh   REAL    NOT NULL DEFAULT 0,
                overspeed_count INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE trip_points (
                trip_id     INTEGER NOT NULL REFERENCES trips(id) ON DELETE CASCADE,
                t           INTEGER NOT NULL,
                lat         REAL    NOT NULL,
                lon         REAL    NOT NULL,
                speed_kmh   REAL    NOT NULL,
                heading     REAL,
                overspeed   INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_trip_points_trip ON trip_points(trip_id, t)")
        createSavedPlaces(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Step-by-step migrations. Never drop user data.
        if (oldVersion < 2) createSavedPlaces(db)
    }

    /** v2: Home / Work / favourite places. */
    private fun createSavedPlaces(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE saved_places (
                id          INTEGER PRIMARY KEY AUTOINCREMENT,
                kind        TEXT    NOT NULL,
                name        TEXT    NOT NULL,
                lat         REAL    NOT NULL,
                lon         REAL    NOT NULL,
                created_at  INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        // Only one Home and one Work.
        db.execSQL("CREATE UNIQUE INDEX idx_saved_places_singleton ON saved_places(kind) WHERE kind IN ('home','work')")
    }

    companion object {
        private const val NAME = "pakmap.db"
        private const val VERSION = 2

        @Volatile
        private var instance: PakMapDatabase? = null

        fun get(context: Context): PakMapDatabase =
            instance ?: synchronized(this) {
                instance ?: PakMapDatabase(context).also { instance = it }
            }
    }
}
