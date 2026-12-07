package pk.pakmap.feature.logbook

import pk.pakmap.core.database.TripDao
import pk.pakmap.core.database.TripPoint
import pk.pakmap.core.database.TripStats
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Where [TripRecorder] sends its data. Calls must return immediately. */
interface TripStore {
    fun startTrip(tripId: Long, startedAt: Long)
    fun appendPoints(tripId: Long, points: List<TripPoint>, stats: TripStats)
    fun endTrip(tripId: Long, endedAt: Long, stats: TripStats)
}

/**
 * Runs all database writes on one background thread, in order, so the UI thread
 * never waits for storage (important on slow head-unit flash memory).
 */
class BackgroundTripStore(private val dao: TripDao) : TripStore {

    private val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "pakmap-trips").apply { priority = Thread.MIN_PRIORITY }
    }

    init {
        executor.execute { dao.closeDanglingTrips() }
    }

    override fun startTrip(tripId: Long, startedAt: Long) =
        run { dao.insertTrip(tripId, startedAt) }

    override fun appendPoints(tripId: Long, points: List<TripPoint>, stats: TripStats) =
        run { dao.appendPoints(tripId, points, stats) }

    override fun endTrip(tripId: Long, endedAt: Long, stats: TripStats) =
        run { dao.endTrip(tripId, endedAt, stats) }

    /** Finishes queued writes (bounded wait) and stops the thread. */
    fun shutdown() {
        executor.shutdown()
        executor.awaitTermination(SHUTDOWN_WAIT_SEC, TimeUnit.SECONDS)
    }

    private fun run(block: () -> Unit) {
        if (executor.isShutdown) return
        executor.execute {
            try {
                block()
            } catch (e: RuntimeException) {
                // A failed write must never crash driving; the trip just misses that batch.
                android.util.Log.e("PakMap", "Trip write failed", e)
            }
        }
    }

    private companion object {
        const val SHUTDOWN_WAIT_SEC = 3L
    }
}
