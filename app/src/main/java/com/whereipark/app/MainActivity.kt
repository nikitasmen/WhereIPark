package com.whereipark.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.whereipark.app.data.ParkingRepository
import com.whereipark.app.location.FusedDeviceLocationProvider
import com.whereipark.app.ui.ParkingScreen
import com.whereipark.app.ui.ParkingViewModel
import com.whereipark.app.ui.ParkingViewModelFactory
import com.whereipark.app.ui.WhereIParkTheme
import com.whereipark.app.util.hasLocationPermission

class MainActivity : ComponentActivity() {
    private val repository by lazy { ParkingRepository.create(applicationContext) }
    private val locationProvider by lazy { FusedDeviceLocationProvider(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val context = LocalContext.current
            val viewModel: ParkingViewModel = viewModel(
                factory = ParkingViewModelFactory(
                    parkingStore = repository,
                    locationProvider = locationProvider
                )
            )
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val locationPermissions = arrayOf(
                android.Manifest.permission.ACCESS_FINE_LOCATION,
                android.Manifest.permission.ACCESS_COARSE_LOCATION
            )
            val permissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { grants ->
                viewModel.refreshPermission(grants.values.any { it })
            }

            LaunchedEffect(Unit) {
                val hasPermission = context.hasLocationPermission()
                viewModel.refreshPermission(hasPermission)
                if (!hasPermission) {
                    permissionLauncher.launch(locationPermissions)
                }
            }

            WhereIParkTheme {
                ParkingScreen(
                    uiState = uiState,
                    onRequestPermission = { permissionLauncher.launch(locationPermissions) },
                    onParkHere = viewModel::parkHere,
                    onSetManualSpot = viewModel::setManualSpot,
                    onClearSpot = viewModel::clearSpot,
                    onSelectVehicle = viewModel::selectVehicle,
                    onAddVehicle = viewModel::addVehicle,
                    onCancelAddingVehicle = viewModel::cancelAddingVehicle,
                    onUpdateVehicleDetails = viewModel::updateVehicleDetails,
                    onRestoreHistorySpot = viewModel::restoreHistorySpot,
                    onDeleteHistoryEntry = viewModel::deleteHistoryEntry
                )
            }
        }
    }
}
