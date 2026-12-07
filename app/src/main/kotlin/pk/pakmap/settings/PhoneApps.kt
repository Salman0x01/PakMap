package pk.pakmap.settings

import android.content.Context
import android.content.Intent

/**
 * Finds and opens the head unit's phone-projection app (CarPlay / Android Auto adapter apps such
 * as EasyConnection, AutoKit or ZLink). PakMap does not implement CarPlay itself — that requires
 * Apple's licensed authentication hardware — it just launches the app the driver picked.
 */
object PhoneApps {

    data class App(val packageName: String, val label: String)

    /** Apps with a launcher icon, excluding PakMap, sorted by name. Known projection apps first. */
    fun launchable(context: Context): List<App> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { App(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }
            .sortedWith(compareBy<App> { !looksLikeProjectionApp(it) }.thenBy { it.label.lowercase() })
    }

    fun label(context: Context, packageName: String): String? = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    } catch (e: Exception) {
        null // app was uninstalled
    }

    /** Opens the app; false if it isn't installed (anymore). */
    fun launch(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    private val PROJECTION_HINTS = listOf("carplay", "easyconn", "autokit", "zlink", "carlink", "android auto", "phonelink", "mirror")

    private fun looksLikeProjectionApp(app: App): Boolean {
        val text = (app.label + " " + app.packageName).lowercase()
        return PROJECTION_HINTS.any { it in text }
    }
}
