package pk.pakmap.feature.map.radar

import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.util.Log
import org.oscim.core.MercatorProjection
import org.oscim.core.Tile
import org.oscim.tiling.source.mapfile.MapFile
import org.oscim.tiling.source.mapfile.MapFileTileSource
import java.io.Closeable
import java.io.File
import kotlin.math.cos

/**
 * Reads the roads around the car from the offline map for the radar, on its own background
 * thread with its own map reader (no second map engine: VTM supports only one map view).
 * Re-reads when the car has moved [RELOAD_M] from the last centre.
 */
internal class RadarSource(mapFile: File) : Closeable {

    /** Roads around [originLat]/[originLon], already drawn (bitmap centre = origin). */
    class Roads(val originLat: Double, val originLon: Double, val bitmap: android.graphics.Bitmap)

    private val thread = HandlerThread("pakmap-radar", Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
    private val worker = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private val source = MapFileTileSource().apply {
        setMapFile(mapFile.absolutePath)
        setPreferredLanguage("en")
    }
    private var reader: MapFile? = null
    @Volatile private var busy = false
    private var lastLat = Double.NaN
    private var lastLon = Double.NaN

    /** Loads roads around the car if it moved far enough; [onLoaded] runs on the main thread. */
    fun update(lat: Double, lon: Double, onLoaded: (Roads) -> Unit) {
        if (busy) return
        if (!lastLat.isNaN() && distanceM(lat, lon, lastLat, lastLon) < RELOAD_M) return
        busy = true
        lastLat = lat
        lastLon = lon
        worker.post {
            val roads = try {
                read(lat, lon)
            } catch (e: Exception) {
                Log.w("PakMap", "Radar read failed", e)
                null
            }
            busy = false
            if (roads != null) main.post { onLoaded(roads) }
        }
    }

    override fun close() {
        worker.post {
            reader?.dispose()
            reader = null
            source.close()
        }
        thread.quitSafely()
    }

    private fun read(lat: Double, lon: Double): Roads? {
        val map = reader ?: run {
            val opened = source.open()
            if (!opened.isSuccess) {
                Log.w("PakMap", "Radar: map open failed: ${opened.errorMessage}")
                return null
            }
            MapFile(source).also { reader = it }
        }
        val dLat = RADIUS_M / M_PER_DEG_LAT
        val dLon = RADIUS_M / (M_PER_DEG_LAT * cos(Math.toRadians(lat)))
        val z = ZOOM.toByte()
        // One tile at a time: reading a multi-tile block returned only its first tile.
        val x0 = MercatorProjection.longitudeToTileX(lon - dLon, z)
        val x1 = MercatorProjection.longitudeToTileX(lon + dLon, z)
        val y0 = MercatorProjection.latitudeToTileY(lat + dLat, z)
        val y1 = MercatorProjection.latitudeToTileY(lat - dLat, z)
        val ways = ArrayList<org.oscim.tiling.source.mapfile.Way>()
        for (x in x0..x1) for (y in y0..y1) {
            map.readMapData(Tile(x, y, z))?.ways?.let { ways += it }
        }
        if (ways.isEmpty()) Log.w("PakMap", "Radar: no map data at $lat,$lon")

        val kx = M_PER_DEG_LAT * cos(Math.toRadians(lat))
        val major = ArrayList<FloatArray>()
        val minor = ArrayList<FloatArray>()
        for (way in ways) {
            val highway = way.tags.firstOrNull { it.key == "highway" }?.value ?: continue
            val bucket = when (highway) {
                in MAJOR -> major
                in MINOR -> minor
                else -> continue
            }
            for (part in way.geoPoints) {
                if (part.size < 2) continue
                bucket += FloatArray(part.size * 2) { i ->
                    val p = part[i / 2]
                    if (i % 2 == 0) ((p.longitude - lon) * kx).toFloat() else ((p.latitude - lat) * M_PER_DEG_LAT).toFloat()
                }
            }
        }
        Log.d("PakMap", "Radar: ${ways.size} ways, ${major.size} main roads, ${minor.size} streets")
        return Roads(lat, lon, RadarView.render(major, minor, RADIUS_M)) // drawn here, off the UI thread
    }

    private fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val kx = M_PER_DEG_LAT * cos(Math.toRadians(lat1))
        return kotlin.math.hypot((lon2 - lon1) * kx, (lat2 - lat1) * M_PER_DEG_LAT)
    }

    companion object {
        private const val M_PER_DEG_LAT = 111_000.0
        /** Roads loaded this far around the car (radar shows ~1 km; margin for driving on). */
        const val RADIUS_M = 2_500.0
        private const val RELOAD_M = 800.0
        /** Zoom-15 tiles (~1 km): every drivable road, without street-level detail. */
        private const val ZOOM = 15
        private val MAJOR = setOf("motorway", "trunk", "primary", "secondary", "motorway_link", "trunk_link", "primary_link")
        private val MINOR = setOf("tertiary", "secondary_link", "tertiary_link", "residential", "unclassified", "living_street", "road", "service")
    }
}
