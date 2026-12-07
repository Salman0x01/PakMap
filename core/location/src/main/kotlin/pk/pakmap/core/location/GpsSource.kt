package pk.pakmap.core.location

import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock

/**
 * Raw GPS through Android's own LocationManager — no Google Play Services,
 * so it works on de-Googled / outdated head units.
 *
 * Caller must hold ACCESS_FINE_LOCATION before calling [start].
 */
class GpsSource(context: Context) {

    interface Listener {
        fun onFix(fix: Fix)
        fun onGpsAvailability(enabled: Boolean)
    }

    private val locationManager =
        context.applicationContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val processor = FixProcessor()
    private var listener: Listener? = null

    private val androidListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val fix = processor.process(
                lat = location.latitude,
                lon = location.longitude,
                // Head-unit chips often send stale/repeated GPS times: use the device clocks.
                timeMs = System.currentTimeMillis(),
                // When the reading was TAKEN (Android stamps it on arrival from the chip), not when
                // our callback ran: after the app stalls, queued readings arrive in a burst and
                // arrival times made speed explode (245 km/h). Falls back to now if unset.
                elapsedMs = location.elapsedRealtimeNanos.takeIf { it > 0 }?.div(1_000_000) ?: SystemClock.elapsedRealtime(),
                // Some chips report 0 m ("perfect"), which is never true: treat it as unknown.
                accuracyM = if (location.hasAccuracy() && location.accuracy >= MIN_REAL_ACCURACY_M) location.accuracy else UNKNOWN_ACCURACY_M,
                chipSpeedMps = if (location.hasSpeed()) location.speed else null,
                chipBearingDeg = if (location.hasBearing()) location.bearing else null,
            ) ?: return
            listener?.onFix(fix)
        }

        @Deprecated("Still called on Android 6")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) { listener?.onGpsAvailability(true) }
        override fun onProviderDisabled(provider: String) { listener?.onGpsAvailability(false) }
    }

    /** Heading to assume until the car moves (where it was pointing when last parked). */
    fun seedHeading(deg: Float?) = processor.seedHeading(deg)

    val isGpsEnabled: Boolean
        get() = locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)

    @Throws(SecurityException::class)
    fun start(listener: Listener) {
        this.listener = listener
        processor.reset()
        listener.onGpsAvailability(isGpsEnabled)
        locationManager.requestLocationUpdates(
            LocationManager.GPS_PROVIDER, UPDATE_INTERVAL_MS, 0f, androidListener, Looper.getMainLooper(),
        )
    }

    fun stop() {
        locationManager.removeUpdates(androidListener)
        listener = null
    }

    private companion object {
        /** 0 = every reading the chip makes (1–10 per second): speed and heading react sooner. */
        const val UPDATE_INTERVAL_MS = 0L
        const val UNKNOWN_ACCURACY_M = 15f
        const val MIN_REAL_ACCURACY_M = 1f
    }
}
