package com.whereipark.app.bluetooth

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.whereipark.app.data.ParkingRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Phone dropped a Bluetooth link. If it was a car linked to a vehicle, save where it is parked. */
class CarDisconnectReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_DISCONNECTED) return
        val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            ?: return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val vehicleId = ParkingRepository.create(app).bluetoothLinks.first()[device.address] ?: return@launch
                // Allowed from background: Android exempts BLUETOOTH_CONNECT broadcasts from the FGS start ban.
                ContextCompat.startForegroundService(app, ParkedLocationService.intent(app, vehicleId))
            } catch (e: Exception) {
                Log.w("CarDisconnect", "Could not start parked-location service", e)
            } finally {
                pending.finish()
            }
        }
    }
}
