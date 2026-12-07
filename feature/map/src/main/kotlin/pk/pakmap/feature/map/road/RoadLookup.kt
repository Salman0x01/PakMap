package pk.pakmap.feature.map.road

import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.util.Log
import org.oscim.core.MercatorProjection
import org.oscim.core.Tile
import org.oscim.tiling.source.mapfile.MapFile
import org.oscim.tiling.source.mapfile.MapFileTileSource
import pk.pakmap.core.location.Fix
import java.io.Closeable
import java.io.File

/**
 * Finds the current road (name, class, limit) straight from the offline .map file,
 * on its own low-priority thread with its own file handle (never blocks rendering).
 * Lookups are skipped while one is still running, so it can't pile up on slow hardware.
 */
class RoadLookup(mapFile: File) : Closeable {

    private val thread = HandlerThread("pakmap-road", Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
    private val worker = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())

    private val tileSource = MapFileTileSource().apply {
        setMapFile(mapFile.absolutePath)
        setPreferredLanguage("en")
    }
    private var reader: MapFile? = null

    @Volatile
    private var busy = false
    private var lastResult: RoadInfo? = null

    /** Runs a lookup for [fix]; [callback] receives the road and its shape (or null) on the main thread. */
    fun lookup(fix: Fix, callback: (RoadMatcher.Match?) -> Unit) {
        if (busy) return
        busy = true
        worker.post {
            val result = try {
                find(fix, lastResult)
            } catch (e: Exception) {
                Log.w(TAG, "Road lookup failed", e)
                null
            }
            lastResult = result?.info
            busy = false
            main.post { callback(result) }
        }
    }

    /**
     * Looks up several points in one go (e.g. the road after each turn of a route).
     * Runs after any pending lookup on the same worker; [callback] gets one result per point.
     */
    fun lookupBatch(points: List<Fix>, callback: (List<RoadInfo?>) -> Unit) {
        worker.post {
            val results = points.map { p ->
                try {
                    find(p, previous = null)?.info
                } catch (e: Exception) {
                    Log.w(TAG, "Road lookup failed", e)
                    null
                }
            }
            main.post { callback(results) }
        }
    }

    override fun close() {
        worker.post {
            reader?.dispose()
            reader = null
            tileSource.close()
        }
        thread.quitSafely()
    }

    private fun openReader(): MapFile? {
        reader?.let { return it }
        val result = tileSource.open()
        if (!result.isSuccess) {
            Log.w(TAG, "Cannot open map for road lookup: ${result.errorMessage}")
            return null
        }
        return MapFile(tileSource).also { reader = it }
    }

    private fun find(fix: Fix, previous: RoadInfo?): RoadMatcher.Match? {
        val map = openReader() ?: return null
        val zoom = ZOOM.toByte()
        val upperLeft = Tile(
            MercatorProjection.longitudeToTileX(fix.lon - MARGIN_DEG, zoom),
            MercatorProjection.latitudeToTileY(fix.lat + MARGIN_DEG, zoom),
            zoom,
        )
        val lowerRight = Tile(
            MercatorProjection.longitudeToTileX(fix.lon + MARGIN_DEG, zoom),
            MercatorProjection.latitudeToTileY(fix.lat - MARGIN_DEG, zoom),
            zoom,
        )
        val ways = map.readMapData(upperLeft, lowerRight)?.ways ?: return null

        val candidates = ArrayList<RoadMatcher.Candidate>()
        for (way in ways) {
            var highway: String? = null
            var name: String? = null
            var ref: String? = null
            var maxspeed: String? = null
            var oneway: String? = null
            for (tag in way.tags) {
                when (tag.key) {
                    "highway" -> highway = tag.value
                    "name" -> name = tag.value
                    "ref" -> ref = tag.value
                    "maxspeed" -> maxspeed = tag.value
                    "oneway" -> oneway = tag.value
                }
            }
            val roadClass = RoadClass.fromOsm(highway) ?: continue
            val isMotorway = roadClass == RoadClass.MOTORWAY || roadClass == RoadClass.MOTORWAY_LINK
            val direction = when (oneway) {
                "yes", "true", "1" -> 1
                "-1", "reverse" -> -1
                "no", "false", "0" -> 0
                else -> if (isMotorway) 1 else 0 // motorways are one-way unless tagged otherwise
            }
            val info = RoadInfo(
                name?.takeIf { it.isNotBlank() },
                ref?.takeIf { it.isNotBlank() },
                roadClass,
                SpeedLimits.parseMaxspeed(maxspeed),
            )
            for (part in way.geoPoints) {
                if (part.size < 2) continue
                candidates += RoadMatcher.Candidate(
                    info,
                    DoubleArray(part.size) { part[it].latitude },
                    DoubleArray(part.size) { part[it].longitude },
                    direction,
                )
            }
        }
        return RoadMatcher.matchShape(fix.lat, fix.lon, fix.headingDeg, candidates, previous)
    }

    private companion object {
        const val TAG = "PakMap"

        /** Zoom 16 has every drivable road and still small tiles. */
        const val ZOOM = 16

        /** ~60 m margin so a road just across a tile edge is found. */
        const val MARGIN_DEG = 0.0006
    }
}
