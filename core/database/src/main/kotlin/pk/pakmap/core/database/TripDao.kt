package pk.pakmap.core.database

import android.content.ContentValues

/** A recorded GPS point belonging to a trip. */
data class TripPoint(
    val timeMs: Long,
    val lat: Double,
    val lon: Double,
    val speedKmh: Float,
    val headingDeg: Float?,
    val overspeed: Boolean,
)

/** Running totals of a trip. */
data class TripStats(
    val distanceM: Double,
    val movingTimeS: Long,
    val maxSpeedKmh: Float,
    val overspeedCount: Int,
)

/**
 * Blocking SQLite access for trips. Call from a background thread only.
 * Every write is a single transaction, so a power cut never leaves half a batch.
 */
class TripDao(private val db: PakMapDatabase) {

    fun insertTrip(id: Long, startedAt: Long) {
        db.writableDatabase.insertOrThrow(
            "trips", null,
            ContentValues().apply {
                put("id", id)
                put("started_at", startedAt)
            },
        )
    }

    fun appendPoints(tripId: Long, points: List<TripPoint>, stats: TripStats) {
        val w = db.writableDatabase
        w.beginTransaction()
        try {
            val stmt = w.compileStatement(
                "INSERT INTO trip_points (trip_id, t, lat, lon, speed_kmh, heading, overspeed) VALUES (?,?,?,?,?,?,?)",
            )
            for (p in points) {
                stmt.clearBindings()
                stmt.bindLong(1, tripId)
                stmt.bindLong(2, p.timeMs)
                stmt.bindDouble(3, p.lat)
                stmt.bindDouble(4, p.lon)
                stmt.bindDouble(5, p.speedKmh.toDouble())
                if (p.headingDeg != null) stmt.bindDouble(6, p.headingDeg.toDouble()) else stmt.bindNull(6)
                stmt.bindLong(7, if (p.overspeed) 1 else 0)
                stmt.executeInsert()
            }
            updateStats(tripId, stats)
            w.setTransactionSuccessful()
        } finally {
            w.endTransaction()
        }
    }

    fun endTrip(tripId: Long, endedAt: Long, stats: TripStats) {
        val w = db.writableDatabase
        w.beginTransaction()
        try {
            updateStats(tripId, stats)
            w.update("trips", ContentValues().apply { put("ended_at", endedAt) }, "id = ?", arrayOf(tripId.toString()))
            w.setTransactionSuccessful()
        } finally {
            w.endTransaction()
        }
    }

    /**
     * Closes trips left open by a crash or power cut, using their last recorded point.
     * Trips with no points at all are removed.
     */
    fun closeDanglingTrips() {
        val w = db.writableDatabase
        w.beginTransaction()
        try {
            w.execSQL(
                """
                UPDATE trips SET ended_at =
                    (SELECT MAX(t) FROM trip_points WHERE trip_points.trip_id = trips.id)
                WHERE ended_at IS NULL
                """.trimIndent(),
            )
            w.execSQL("DELETE FROM trips WHERE ended_at IS NULL")
            w.setTransactionSuccessful()
        } finally {
            w.endTransaction()
        }
    }

    private fun updateStats(tripId: Long, s: TripStats) {
        db.writableDatabase.update(
            "trips",
            ContentValues().apply {
                put("distance_m", s.distanceM)
                put("moving_time_s", s.movingTimeS)
                put("max_speed_kmh", s.maxSpeedKmh.toDouble())
                put("overspeed_count", s.overspeedCount)
            },
            "id = ?", arrayOf(tripId.toString()),
        )
    }
}
