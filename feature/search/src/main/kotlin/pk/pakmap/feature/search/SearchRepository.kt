package pk.pakmap.feature.search

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.os.Handler
import android.os.Looper
import android.util.Log
import pk.pakmap.core.location.LatLon
import java.io.File
import java.util.concurrent.Executors

/**
 * Offline place search over the prebuilt index (tools/search-index → pakistan-search.db).
 * Opened read-only; queries run on a background thread, newest query wins.
 */
class SearchRepository(private val dbFile: File) : AutoCloseable {

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "pakmap-search") }
    private val main = Handler(Looper.getMainLooper())
    private var db: SQLiteDatabase? = null

    @Volatile
    private var latestRequest = 0
    /** Separate from text search so a background nearby refresh never cancels typing results. */
    private var latestNearby = 0

    /** Searches for [text]; [callback] runs on the main thread, only for the newest request. */
    fun search(text: String, near: LatLon?, callback: (List<Place>) -> Unit) {
        val id = ++latestRequest
        worker.execute {
            if (id != latestRequest) return@execute // user kept typing
            val t0 = System.nanoTime()
            val results = try {
                query(text, near)
            } catch (e: SQLiteException) {
                Log.e("PakMap", "Search failed", e)
                emptyList()
            }
            Log.i("PakMap", "Search '$text': ${results.size} results in ${(System.nanoTime() - t0) / 1_000_000} ms")
            main.post { if (id == latestRequest) callback(results) }
        }
    }

    /**
     * Nearest places of the given types (e.g. fuel stations), closest first.
     * Searches growing boxes around [near] so it stays fast on a head unit.
     */
    fun nearby(filters: Set<PoiFilter>, near: LatLon, callback: (List<Place>) -> Unit) {
        val id = ++latestNearby
        worker.execute {
            if (id != latestNearby) return@execute
            val results = try {
                queryNearby(filters, near)
            } catch (e: SQLiteException) {
                Log.e("PakMap", "Nearby search failed", e)
                emptyList()
            }
            main.post { if (id == latestNearby) callback(results) }
        }
    }

    private fun queryNearby(filters: Set<PoiFilter>, near: LatLon): List<Place> {
        val categories = filters.flatMap { it.dbCategories }.distinct()
        if (categories.isEmpty()) return emptyList()
        val database = open()
        val marks = categories.joinToString(",") { "?" }
        // Nearest first (flat-earth squared distance, longitude scaled by cos² of the latitude),
        // so the cap keeps the closest places even in dense city centres.
        val sql = """
            SELECT name, kind, category, area, lat, lon, rank FROM place
            WHERE category IN ($marks) AND lat BETWEEN ? AND ? AND lon BETWEEN ? AND ?
            ORDER BY (lat - ?) * (lat - ?) + (lon - ?) * (lon - ?) * ?
            LIMIT $NEARBY_CANDIDATES
        """
        val cos = Math.cos(Math.toRadians(near.lat))
        val order = listOf(near.lat, near.lat, near.lon, near.lon, cos * cos)
        for (radiusKm in NEARBY_RADII_KM) {
            val dLat = radiusKm / 111.0
            val dLon = radiusKm / (111.0 * cos)
            val box = listOf(near.lat - dLat, near.lat + dLat, near.lon - dLon, near.lon + dLon)
            val args = categories + (box + order).map { it.toString() }
            val found = database.rawQuery(sql, args.toTypedArray()).use { c ->
                buildList {
                    while (c.moveToNext()) {
                        add(Place(c.getString(0), c.getString(1), c.getString(2), c.getString(3),
                            LatLon(c.getDouble(4), c.getDouble(5)), c.getInt(6)))
                    }
                }
            }
            if (found.size >= NEARBY_MIN_RESULTS || radiusKm == NEARBY_RADII_KM.last()) {
                return found.sortedBy { it.position.distanceTo(near) }.take(MAX_RESULTS)
            }
        }
        return emptyList()
    }

    override fun close() {
        latestRequest++
        latestNearby++
        worker.execute { db?.close(); db = null }
        worker.shutdown()
    }

    private fun query(text: String, near: LatLon?): List<Place> {
        SearchQuery.parseCoordinates(text)?.let { p ->
            return listOf(Place(String.format(java.util.Locale.US, "%.5f, %.5f", p.lat, p.lon), "coordinates", null, null, p, 0))
        }
        val any = SearchQuery.toFts(text) ?: return emptyList()
        val nameOnly = SearchQuery.toFtsNameOnly(text) ?: return emptyList()
        val database = open()
        // 1) Name matches first: "Peshawar" must find the city, not thousands of roads *in* Peshawar.
        // 2) Then matches on category/area ("hospital lahore") to fill up.
        // Cities/towns/villages by name are always candidates, however far away ("Lahore" from Peshawar).
        val major = fetch(database, nameOnly, near = null, sql = SQL_MAJOR)
        val byName = fetch(database, nameOnly, near)
        val extra = if (byName.size < MAX_RESULTS) fetch(database, any, near) else emptyList()
        val all = LinkedHashSet(major).apply { addAll(byName); addAll(extra) }.toList()
        return SearchQuery.rank(text, all, near).take(MAX_RESULTS)
    }

    private fun fetch(database: SQLiteDatabase, match: String, near: LatLon?, sql: String = SQL): List<Place> {
        val args = if (sql === SQL_MAJOR) {
            arrayOf(match)
        } else {
            val lat = (near?.lat ?: 0.0).toString()
            val lon = (near?.lon ?: 0.0).toString()
            arrayOf(match, lat, lat, lon, lon, if (near != null) DISTANCE_WEIGHT else "0")
        }
        return database.rawQuery(sql, args).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        Place(
                            name = c.getString(0),
                            kind = c.getString(1),
                            category = c.getString(2),
                            area = c.getString(3),
                            position = LatLon(c.getDouble(4), c.getDouble(5)),
                            rank = c.getInt(6),
                        ),
                    )
                }
            }
        }
    }

    private fun open(): SQLiteDatabase = db ?: SQLiteDatabase.openDatabase(
        dbFile.absolutePath, null,
        SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
    ).also { db = it }

    private companion object {
        /**
         * Candidates nearest to the car first (squared-degree distance; with no position the
         * weight is 0 and importance decides), so the cap keeps the closest matches. Big
         * places far away come in through [SQL_MAJOR]; [SearchQuery.rank] sets the final order.
         */
        const val SQL = """
            SELECT p.name, p.kind, p.category, p.area, p.lat, p.lon, p.rank
            FROM place_fts f JOIN place p ON p.id = f.docid
            WHERE place_fts MATCH ?
            ORDER BY ((p.lat - ?) * (p.lat - ?) + (p.lon - ?) * (p.lon - ?)) * ? ASC, p.rank DESC
            LIMIT 400
        """
        const val DISTANCE_WEIGHT = "1"

        /** Settlements whose name matches, regardless of distance. */
        const val SQL_MAJOR = """
            SELECT p.name, p.kind, p.category, p.area, p.lat, p.lon, p.rank
            FROM place_fts f JOIN place p ON p.id = f.docid
            WHERE place_fts MATCH ? AND p.rank >= 50
            ORDER BY p.rank DESC
            LIMIT 20
        """
        const val MAX_RESULTS = 60
        val NEARBY_RADII_KM = listOf(3.0, 10.0, 30.0, 100.0)
        const val NEARBY_MIN_RESULTS = 15
        /** Rows read per nearby lookup (nearest first) before the exact distance sort. */
        const val NEARBY_CANDIDATES = 500
    }
}
