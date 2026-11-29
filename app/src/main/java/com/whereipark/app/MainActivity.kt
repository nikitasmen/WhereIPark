package com.whereipark.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whereipark.app.data.ParkingRepository
import com.whereipark.app.data.ParkingSync
import com.whereipark.app.location.FusedDeviceLocationProvider
import com.whereipark.app.ui.ParkingScreen
import com.whereipark.app.ui.ParkingViewModel
import com.whereipark.app.ui.ParkingViewModelFactory
import com.whereipark.app.ui.WhereIParkTheme
import com.whereipark.app.update.AppUpdate
import com.whereipark.app.update.fetchAppUpdate
import com.whereipark.app.util.hasLocationPermission

class MainActivity : ComponentActivity() {
    private val viewModel: ParkingViewModel by viewModels {
        ParkingViewModelFactory(
            parkingStore = ParkingRepository.create(applicationContext),
            locationProvider = FusedDeviceLocationProvider(applicationContext),
            sync = ParkingSync.create(applicationContext)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleSignInRedirect(intent)

        setContent {
            val context = LocalContext.current
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.syncWithServer() }
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            // Debug builds are signed with a different key and can't install the release APK.
            val update by produceState<AppUpdate?>(null) {
                if (!BuildConfig.DEBUG) value = fetchAppUpdate(BuildConfig.VERSION_NAME)
            }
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
                    onDeleteHistoryEntry = viewModel::deleteHistoryEntry,
                    onLinkCarBluetooth = viewModel::linkCarBluetooth,
                    onSignIn = {
                        viewModel.signIn(deviceName = Build.MODEL) { url ->
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    },
                    availableUpdate = update?.version,
                    // ponytail: the browser downloads the APK and the user taps it to install; in-app install needs FileProvider + REQUEST_INSTALL_PACKAGES
                    onInstallUpdate = { update?.let { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it.apkUrl))) } }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleSignInRedirect(intent)
    }

    /** The browser returns from the park server's /login with whereipark://auth?code=… */
    private fun handleSignInRedirect(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "whereipark" || data.host != "auth") return
        data.getQueryParameter("code")?.let(viewModel::completeSignIn)
    }
}
