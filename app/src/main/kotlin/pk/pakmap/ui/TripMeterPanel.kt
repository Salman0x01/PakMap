package pk.pakmap.ui

import android.content.Context
import android.text.format.DateFormat
import android.view.View
import android.widget.TextView
import pk.pakmap.R
import pk.pakmap.core.location.Fix
import pk.pakmap.feature.logbook.TripMeter
import java.util.Date
import kotlin.math.roundToInt

/**
 * Trip computer shown above the speedometer (tap the gauge to show/hide):
 * - **This drive**: starts at zero every time PakMap starts (i.e. every car start);
 * - **Trip A**: keeps adding up across drives until the driver taps Reset (saved on the unit).
 */
class TripMeterPanel(private val root: View, private val toggle: View) {

    private val context: Context = root.context
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val driveText: TextView = root.findViewById(R.id.trip_drive_values)
    private val tripAText: TextView = root.findViewById(R.id.trip_a_values)
    private val tripASince: TextView = root.findViewById(R.id.trip_a_since)

    private val drive = TripMeter()
    private val tripA = TripMeter(loadTripA())
    private var lastSaveMs = 0L
    private var lastShownMs = 0L

    init {
        toggle.setOnClickListener {
            root.visibility = if (root.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            render()
        }
        root.findViewById<View>(R.id.trip_a_reset).setOnClickListener {
            tripA.reset(System.currentTimeMillis())
            save()
            render()
        }
        render()
    }

    fun onFix(fix: Fix) {
        drive.onFix(fix)
        tripA.onFix(fix)
        val now = fix.timeMs
        if (now - lastSaveMs > SAVE_EVERY_MS) {
            lastSaveMs = now
            save()
        }
        if (root.visibility == View.VISIBLE && now - lastShownMs > SHOW_EVERY_MS) {
            lastShownMs = now
            render()
        }
    }

    /** Call from onPause so Trip A survives the car being switched off. */
    fun save() {
        val s = tripA.state
        prefs.edit()
            .putFloat(KEY_DIST, s.distanceM.toFloat())
            .putLong(KEY_MOVING, s.movingMs)
            .putFloat(KEY_MAX, s.maxKmh)
            .putLong(KEY_SINCE, s.sinceMs)
            .apply()
    }

    private fun loadTripA() = TripMeter.State(
        distanceM = prefs.getFloat(KEY_DIST, 0f).toDouble(),
        movingMs = prefs.getLong(KEY_MOVING, 0L),
        maxKmh = prefs.getFloat(KEY_MAX, 0f),
        sinceMs = prefs.getLong(KEY_SINCE, 0L),
    )

    private fun render() {
        driveText.text = line(drive.state)
        tripAText.text = line(tripA.state)
        val since = tripA.state.sinceMs
        tripASince.text = if (since > 0) {
            context.getString(R.string.trip_since, DateFormat.getMediumDateFormat(context).format(Date(since)) +
                " " + DateFormat.getTimeFormat(context).format(Date(since)))
        } else ""
    }

    private fun line(s: TripMeter.State): String {
        val km = s.distanceM / 1000.0
        val min = (s.movingMs / 60_000L).toInt()
        val time = when {
            min >= 60 -> "${min / 60} h ${min % 60} min"
            min >= 1 -> "$min min"
            else -> "${s.movingMs / 1000} s"
        }
        return context.getString(R.string.trip_values, km, s.averageKmh.roundToInt(), s.maxKmh.roundToInt(), time)
    }

    private companion object {
        const val PREFS = "pakmap_trip_meter"
        const val KEY_DIST = "a_distance_m"
        const val KEY_MOVING = "a_moving_ms"
        const val KEY_MAX = "a_max_kmh"
        const val KEY_SINCE = "a_since_ms"
        const val SAVE_EVERY_MS = 30_000L
        const val SHOW_EVERY_MS = 1_000L
    }
}
