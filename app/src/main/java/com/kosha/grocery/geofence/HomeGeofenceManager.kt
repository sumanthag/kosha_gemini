package com.kosha.grocery.geofence

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingClient
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.kosha.grocery.data.preferences.HomeGeofenceConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale

data class CapturedLocation(
    val latitude: Double,
    val longitude: Double,
    val addressLabel: String
)

class HomeGeofenceManager(private val context: Context) {

    companion object {
        const val HOME_GEOFENCE_ID = "kosha_home_geofence"
        private const val GEOFENCE_RESPONSIVENESS_MS = 5_000
    }

    private val geofencingClient: GeofencingClient = LocationServices.getGeofencingClient(context)
    private val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)

    fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    fun hasBackgroundLocationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return hasFineLocationPermission()
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isIgnoringBatteryOptimizations(): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return true
        return powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun isOnePlusDevice(): Boolean =
        Build.MANUFACTURER.contains("oneplus", ignoreCase = true) ||
            Build.BRAND.contains("oneplus", ignoreCase = true)

    private fun geofencePendingIntent(): PendingIntent {
        val intent = Intent(context, GeofenceBroadcastReceiver::class.java)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(context, 2001, intent, flags)
    }

    @SuppressLint("MissingPermission")
    suspend fun registerHomeGeofence(config: HomeGeofenceConfig): Result<Unit> {
        val lat = config.latitude
        val lng = config.longitude
        if (lat == null || lng == null) {
            return Result.failure(IllegalStateException("Home coordinates are not set yet."))
        }
        if (!hasFineLocationPermission()) {
            return Result.failure(SecurityException("Precise location permission is required."))
        }
        if (!hasBackgroundLocationPermission()) {
            return Result.failure(
                SecurityException("Allow location 'All the time' for background geofencing.")
            )
        }

        val geofence = Geofence.Builder()
            .setRequestId(HOME_GEOFENCE_ID)
            .setCircularRegion(lat, lng, config.radiusMeters.coerceIn(100f, 1000f))
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(
                Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT
            )
            .setNotificationResponsiveness(GEOFENCE_RESPONSIVENESS_MS)
            .build()

        val request = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofence(geofence)
            .build()

        return runCatching {
            geofencingClient.removeGeofences(listOf(HOME_GEOFENCE_ID)).await()
            geofencingClient.addGeofences(request, geofencePendingIntent()).await()
            Unit
        }
    }

    suspend fun removeHomeGeofence(): Result<Unit> = runCatching {
        geofencingClient.removeGeofences(listOf(HOME_GEOFENCE_ID)).await()
        Unit
    }

    @SuppressLint("MissingPermission")
    suspend fun captureCurrentLocation(): Result<CapturedLocation> {
        if (!hasFineLocationPermission()) {
            return Result.failure(SecurityException("Grant precise location permission first."))
        }
        return runCatching {
            val tokenSource = CancellationTokenSource()
            val location: Location = fusedLocationClient
                .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, tokenSource.token)
                .await()
                ?: fusedLocationClient.lastLocation.await()
                ?: error("Could not acquire GPS fix. Make sure Location is turned on.")

            val label = reverseGeocodeLabel(location.latitude, location.longitude)
            CapturedLocation(
                latitude = location.latitude,
                longitude = location.longitude,
                addressLabel = label
            )
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun reverseGeocodeLabel(lat: Double, lng: Double): String =
        withContext(Dispatchers.IO) {
            val fallback = String.format(Locale.US, "%.5f, %.5f", lat, lng)
            if (!Geocoder.isPresent()) return@withContext fallback
            try {
                val geocoder = Geocoder(context, Locale.getDefault())
                val addresses = geocoder.getFromLocation(lat, lng, 1)
                val first = addresses?.firstOrNull() ?: return@withContext fallback
                listOfNotNull(
                    first.subLocality,
                    first.locality,
                    first.adminArea
                ).distinct().take(2).joinToString(", ").ifBlank { fallback }
            } catch (_: Exception) {
                fallback
            }
        }
}
