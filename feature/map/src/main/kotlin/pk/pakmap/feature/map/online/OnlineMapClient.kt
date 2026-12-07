package pk.pakmap.feature.map.online

import android.util.Log
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * HTTP for the online map, with a size-capped disk cache: tiles are versioned and cacheable
 * for years, so areas already seen load from the cache — also when the internet drops — and
 * the oldest tiles are dropped when the cache is full.
 */
class OnlineMapClient(cacheDir: File, cacheBytes: Long, userAgent: String) {

    internal val http: OkHttpClient = OkHttpClient.Builder()
        .cache(Cache(cacheDir, cacheBytes))
        .connectTimeout(CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_S, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", userAgent).build())
        }
        .build()

    /** The current tile URL from the TileJSON; blocking, call off the main thread. Null if offline. */
    fun fetchTileUrl(): TileUrl? = try {
        val request = Request.Builder().url(OpenFreeMap.TILEJSON_URL).cacheControl(CacheControl.FORCE_NETWORK).build()
        http.newCall(request).execute().use { r ->
            if (r.isSuccessful) r.body?.string()?.let(TileUrl::fromTileJson) else null
        }
    } catch (e: IOException) {
        Log.w("PakMap", "Online map unavailable: ${e.message}")
        null
    }

    fun close() {
        runCatching { http.cache?.close() }
    }

    private companion object {
        const val CONNECT_TIMEOUT_S = 10L
        const val READ_TIMEOUT_S = 20L
    }
}
