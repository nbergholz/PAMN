package com.ulpgc.tripping.data.remote

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import com.ulpgc.tripping.data.model.GeoPoint
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * The device's own position (Fase 3, point 1): the map opens where the
 * user is instead of in the middle of the ocean.
 */
fun interface CurrentLocation {
    /** Position of the device, or null when it cannot be read. */
    suspend fun current(): GeoPoint?
}

/**
 * True when the app may read the device position. Either permission is
 * enough: on Android 12+ the user may pick "Approximate", which only
 * grants [Manifest.permission.ACCESS_COARSE_LOCATION].
 */
fun hasLocationPermission(context: Context): Boolean =
    listOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION
    ).any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

/**
 * [CurrentLocation] backed by Android's [LocationManager]: the most recent
 * fix the device already knows about, or the first one it can produce when
 * there is none yet. The caller must check [hasLocationPermission] first.
 */
class AndroidCurrentLocation(private val context: Context) : CurrentLocation {

    @Suppress("MissingPermission", "DEPRECATION")
    override suspend fun current(): GeoPoint? {
        val locationManager =
            context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null

        val known = locationManager.allProviders
            .mapNotNull { provider ->
                runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
            }
            .maxByOrNull { it.time }
        if (known != null) return known.toGeoPoint()

        // No fix stored yet, so wait for the first one of the best provider.
        val provider = locationManager.allProviders.firstOrNull {
            runCatching { locationManager.isProviderEnabled(it) }.getOrDefault(false)
        } ?: return null

        return suspendCancellableCoroutine { continuation ->
            fun finish(fix: GeoPoint?) {
                if (continuation.isActive) continuation.resume(fix)
            }

            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    runCatching { locationManager.removeUpdates(this) }
                    finish(location.toGeoPoint())
                }

                override fun onProviderDisabled(provider: String) {
                    runCatching { locationManager.removeUpdates(this) }
                    finish(null)
                }

                // Abstract before API 30, so it has to be implemented.
                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            }

            runCatching {
                locationManager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            }.onFailure { finish(null) }

            continuation.invokeOnCancellation {
                runCatching { locationManager.removeUpdates(listener) }
            }
        }
    }
}

private fun Location.toGeoPoint() = GeoPoint(latitude = latitude, longitude = longitude)
