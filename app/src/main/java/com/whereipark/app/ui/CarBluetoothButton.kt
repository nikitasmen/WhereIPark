package com.whereipark.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

/** Pick which paired Bluetooth device is this car; disconnecting from it auto-saves the spot. */
@Composable
fun CarBluetoothButton(linkedAddress: String?, onLink: (String?) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var showPicker by remember { mutableStateOf(false) }
    var permissionDenied by remember { mutableStateOf(false) }
    val backgroundLocationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun requestBackgroundLocation() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !context.has(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
            backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }
    // Asked first, one dialog at a time; then background location.
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        requestBackgroundLocation()
    }
    val bluetoothLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        showPicker = granted
        permissionDenied = !granted
    }

    // Name lookup needs BLUETOOTH_CONNECT; falls back to a generic label without it.
    val linkedName = linkedAddress?.let { address ->
        remember(address, showPicker) { context.pairedDevices().find { it.first == address }?.second }
    }

    OutlinedButton(
        onClick = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !context.has(Manifest.permission.BLUETOOTH_CONNECT)) {
                bluetoothLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                showPicker = true
            }
        },
        modifier = modifier.fillMaxWidth()
    ) {
        Icon(
            if (linkedAddress != null) Icons.Default.BluetoothConnected else Icons.Default.Bluetooth,
            contentDescription = null
        )
        Spacer(Modifier.size(8.dp))
        Text(
            when {
                linkedAddress == null -> "Connect car Bluetooth"
                linkedName != null -> "Linked to $linkedName"
                else -> "Car Bluetooth linked"
            }
        )
    }

    if (permissionDenied) {
        AlertDialog(
            onDismissRequest = { permissionDenied = false },
            title = { Text("Nearby devices permission needed") },
            text = { Text("To see your car's Bluetooth, allow \"Nearby devices\" in this app's settings.") },
            confirmButton = {
                TextButton(onClick = {
                    permissionDenied = false
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    )
                }) { Text("Open settings") }
            },
            dismissButton = { TextButton(onClick = { permissionDenied = false }) { Text("Not now") } }
        )
    }

    if (!showPicker) return
    val devices = remember { context.pairedDevices() }
    AlertDialog(
        onDismissRequest = { showPicker = false },
        title = { Text("Car Bluetooth") },
        text = {
            Column {
                Text(
                    "Leaving this device saves the spot automatically. Location must be set to \"Allow all the time\".",
                    style = MaterialTheme.typography.bodySmall
                )
                if (devices.isEmpty()) Text("No paired devices. Pair the car with this phone first.")
                TextButton(onClick = {
                    showPicker = false
                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                }) { Text("Open Bluetooth settings") }
                devices.forEach { (address, name) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onLink(address)
                                showPicker = false
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !context.has(Manifest.permission.POST_NOTIFICATIONS)
                                ) {
                                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    requestBackgroundLocation()
                                }
                            }
                            .padding(vertical = 8.dp)
                    ) {
                        RadioButton(selected = address == linkedAddress, onClick = null)
                        Spacer(Modifier.size(8.dp))
                        Text(name)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showPicker = false }) { Text("Close") } },
        dismissButton = linkedAddress?.let {
            { TextButton(onClick = { onLink(null); showPicker = false }) { Text("Unlink") } }
        }
    )
}

private fun Context.has(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

@SuppressLint("MissingPermission") // BLUETOOTH_CONNECT is checked before the picker opens
private fun Context.pairedDevices(): List<Pair<String, String>> = runCatching {
    getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
        .map { device: BluetoothDevice -> device.address to (device.name ?: device.address) }
        .sortedBy { it.second }
}.getOrDefault(emptyList())
