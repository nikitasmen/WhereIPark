package com.whereipark.app.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.whereipark.app.util.hasLocationPermission
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

class FusedDeviceLocationProvider(
    private val context: Context,
    private val client: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)
) : LocationProvider {

    @SuppressLint("MissingPermission")
    override fun locationUpdates(): Flow<LocationSnapshot> = callbackFlow {
        if (!context.hasLocationPermission()) {
            close(LocationUnavailableException("Location permission is missing."))
            return@callbackFlow
        }

        client.lastLocation
            .addOnSuccessListener { location -> location?.let { trySend(it.toSnapshot()) } }

        val request = LocationRequest.Builder(
            Priority.PRIORITY_BALANCED_POWER_ACCURACY,
            LOCATION_UPDATE_INTERVAL_MILLIS
        )
            .setMinUpdateIntervalMillis(LOCATION_FASTEST_UPDATE_MILLIS)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { trySend(it.toSnapshot()) }
            }
        }

        client.requestLocationUpdates(request, callback, Looper.getMainLooper())
            .addOnFailureListener { close(LocationUnavailableException("Location updates failed.", it)) }

        awaitClose { client.removeLocationUpdates(callback) }
    }

    @SuppressLint("MissingPermission")
    override suspend fun getCurrentLocation(timeoutMillis: Long): LocationSnapshot {
        if (!context.hasLocationPermission()) {
            throw LocationUnavailableException("Location permission is missing.")
        }

        val cancellationTokenSource = CancellationTokenSource()
        return try {
            withTimeout(timeoutMillis + LOCATION_TIMEOUT_BUFFER_MILLIS) {
                val request = CurrentLocationRequest.Builder()
                    .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                    .setDurationMillis(timeoutMillis)
                    .setMaxUpdateAgeMillis(MAX_LOCATION_AGE_MILLIS)
                    .build()

                val current = client.getCurrentLocation(request, cancellationTokenSource.token).await()
                val fallback = current ?: client.lastLocation.await()
                fallback?.toSnapshot()
                    ?: throw LocationUnavailableException("Current location is unavailable.")
            }
        } finally {
            cancellationTokenSource.cancel()
        }
    }

    private fun Location.toSnapshot(): LocationSnapshot {
        return LocationSnapshot(
            lat = latitude,
            lng = longitude,
            accuracyMeters = if (hasAccuracy()) accuracy else null,
            timestampMillis = time
        )
    }

    private companion object {
        const val LOCATION_UPDATE_INTERVAL_MILLIS = 5_000L
        const val LOCATION_FASTEST_UPDATE_MILLIS = 2_000L
        const val MAX_LOCATION_AGE_MILLIS = 5_000L
        const val LOCATION_TIMEOUT_BUFFER_MILLIS = 1_000L
    }
}
