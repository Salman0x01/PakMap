package pk.pakmap.autostart

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import pk.pakmap.DriveActivity
import pk.pakmap.core.settings.SettingsStore

/**
 * Opens the map when the head unit boots or wakes (Settings → Head unit → Open automatically),
 * after a short delay so the unit's own start-up apps (Bluetooth, launcher) don't end up on
 * top. The delay is an alarm, so nothing keeps running in the background.
 */
class AutoStartReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val settings = SettingsStore(context).load()
        if (!AutoStart.shouldOpen(intent.action, settings)) return
        Log.i("PakMap", "Auto start (${intent.action}) in ${settings.autoStartDelaySec} s")

        val open = Intent(context, DriveActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        val pending = PendingIntent.getActivity(context, REQUEST_CODE, open, PendingIntent.FLAG_UPDATE_CURRENT)
        if (settings.autoStartDelaySec == 0) {
            pending.send()
            return
        }
        val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        // Exact, and allowed while the unit is still settling after a wake (Doze-safe on API 23).
        alarms.setExactAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + settings.autoStartDelaySec * 1000L,
            pending,
        )
    }

    private companion object {
        const val REQUEST_CODE = 7001
    }
}
