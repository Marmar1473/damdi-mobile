package kz.damdi.courier

import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kz.damdi.courier.core.Point

internal fun acceptableFix(ageMs: Long, accuracy: Float) =
    ageMs in 0L..15_000L && accuracy in 0f..250f

/** One local map request while off shift. A network fix can arrive before the satellite receiver locks. */
internal suspend fun locate(manager: LocationManager): Point? {
    val fixes = Channel<Location>(Channel.UNLIMITED)
    val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val age = SystemClock.elapsedRealtime() - location.elapsedRealtimeNanos / 1_000_000
            if (location.hasAccuracy() && acceptableFix(age, location.accuracy)) fixes.trySend(location)
        }
        override fun onProviderDisabled(provider: String) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }
    val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER) +
        if (Build.VERSION.SDK_INT >= 31) listOf(LocationManager.FUSED_PROVIDER) else emptyList()
    try {
        var active = false
        for (provider in providers) {
            runCatching {
                if (manager.isProviderEnabled(provider)) {
                    manager.requestLocationUpdates(provider, 1000L, 0f, listener, Looper.getMainLooper())
                    active = true
                }
            }
        }
        if (!active) return null
        var best = withTimeoutOrNull(12_000) { fixes.receive() } ?: return null
        withTimeoutOrNull(2500) {
            while (best.accuracy > 30f) {
                val next = fixes.receive()
                if (next.accuracy < best.accuracy) best = next
            }
        }
        return Point(best.latitude, best.longitude)
    } finally {
        runCatching { manager.removeUpdates(listener) }
        fixes.close()
    }
}
