package pk.pakmap.feature.navigation

import android.content.Context
import pk.pakmap.core.location.LatLon
import java.io.File
import java.io.IOException

/**
 * Offline car routing with BRouter over the Pakistan routing tiles (*.rd5).
 * [route] is blocking (can take a few seconds on a head unit) — call it from a worker thread.
 */
class RouteEngine(context: Context, segmentsDir: File) : Router {

    data class Options(
        val avoidTolls: Boolean = false,
        val avoidMotorways: Boolean = false,
        /** Current driving direction, so a re-route doesn't start with a U-turn. */
        val startHeadingDeg: Float? = null,
    )

    /** @property retryable true when another routing profile may still succeed */
    class RoutingException(message: String, val retryable: Boolean = false) : Exception(message)

    private val runner = BRouterRunner(
        installProfiles(context.applicationContext),
        segmentsDir,
        memoryBudgetMb(context),
    )

    @Throws(RoutingException::class)
    override fun route(points: List<LatLon>, options: Options): Route = runner.route(points, options)

    private companion object {
        const val PROFILE_ASSET_DIR = "brouter/profiles2"
        /** Fastest route first; eco is the fallback (see BRouterRunner.route). */
        val PROFILES = listOf("car-fast.brf", "car-eco.brf")
        val PROFILE_FILES = PROFILES + "lookups.dat"

        /**
         * Like the official BRouter app: use the device's per-app heap limit (typically
         * 96–192 MB on 1 GB units), capped so the map renderer keeps enough room.
         */
        fun memoryBudgetMb(context: Context): Int {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            return (am.memoryClass * 3 / 4).coerceIn(48, 128)
        }

        /**
         * BRouter reads its profile from files; copy them out of the APK once
         * (re-copied when the app is updated, so profile fixes ship with updates).
         */
        fun installProfiles(context: Context): List<File> {
            val dir = File(context.filesDir, PROFILE_ASSET_DIR).apply { mkdirs() }
            val stamp = File(dir, ".installed")
            val version = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
            if (stamp.takeIf { it.exists() }?.readText() != version) {
                for (name in PROFILE_FILES) {
                    val target = File(dir, name)
                    val tmp = File(dir, "$name.tmp")
                    context.assets.open("$PROFILE_ASSET_DIR/$name").use { input ->
                        tmp.outputStream().use { input.copyTo(it) }
                    }
                    if (!tmp.renameTo(target)) {
                        target.delete()
                        if (!tmp.renameTo(target)) throw IOException("Cannot install routing profile $name")
                    }
                }
                stamp.writeText(version)
            }
            return PROFILES.map { File(dir, it) }
        }
    }
}
