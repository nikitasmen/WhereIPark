package com.whereipark.app.bluetooth

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.whereipark.app.R
import com.whereipark.app.data.ParkingRepository
import com.whereipark.app.data.ParkingSync
import com.whereipark.app.location.FusedDeviceLocationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Short-lived foreground service: one GPS fix, save it, upload it, stop. */
class ParkedLocationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val vehicleId = intent?.getStringExtra(EXTRA_VEHICLE_ID)
        if (vehicleId == null || !startInForeground()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        scope.launch {
            try {
                saveParkedSpot(vehicleId)
            } catch (e: Exception) {
                Log.w(TAG, "Could not save parked spot", e)
                ParkNotifications.failed(applicationContext)
            } finally {
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun saveParkedSpot(vehicleId: String) {
        val repository = ParkingRepository.create(applicationContext)
        val vehicle = repository.vehicles.first().find { it.id == vehicleId } ?: return
        // Cold GPS in a garage can be slow; on timeout the provider falls back to the last known fix.
        val location = FusedDeviceLocationProvider(applicationContext).getCurrentLocation(timeoutMillis = GPS_TIMEOUT_MILLIS)
        val spot = vehicle.copy(
            lat = location.lat,
            lng = location.lng,
            accuracyMeters = location.accuracyMeters,
            savedAtMillis = System.currentTimeMillis(),
            notes = null // the old note belongs to the old spot, which moves to history
        )
        repository.save(spot, activate = true)
        ParkNotifications.saved(applicationContext, vehicle.name)
        // No signal underground, or signed out? The upload is retried by the app's sync on next open.
        ParkingSync.create(applicationContext)?.push(spot)
    }

    private fun startInForeground(): Boolean {
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName("Auto-save parking spot")
                .build()
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_car_marker)
            .setContentTitle("Saving where you parked…")
            .setSilent(true)
            .build()
        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            true
        } catch (e: Exception) {
            // Usually: "Allow all the time" location was not granted.
            Log.w(TAG, "Not allowed to start location foreground service", e)
            false
        }
    }

    companion object {
        private const val TAG = "ParkedLocation"
        private const val EXTRA_VEHICLE_ID = "vehicleId"
        private const val CHANNEL_ID = "auto_park"
        private const val NOTIFICATION_ID = 1
        private const val GPS_TIMEOUT_MILLIS = 30_000L

        fun intent(context: Context, vehicleId: String) =
            Intent(context, ParkedLocationService::class.java).putExtra(EXTRA_VEHICLE_ID, vehicleId)
    }
}
