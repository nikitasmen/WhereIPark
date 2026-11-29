package com.whereipark.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import com.whereipark.app.data.ParkingHistoryEntry
import com.whereipark.app.data.ParkingSpot
import com.whereipark.app.data.ParkingStore
import com.whereipark.app.data.ParkingSync
import com.whereipark.app.location.LocationProvider
import com.whereipark.app.location.LocationSnapshot
import com.whereipark.app.util.distanceMeters
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class PermissionState {
    Unknown,
    Granted,
    Denied
}

data class ParkingUiState(
    val permissionState: PermissionState = PermissionState.Unknown,
    val currentLocation: LocationSnapshot? = null,
    val vehicles: List<ParkingSpot> = emptyList(),
    val activeVehicleId: String? = null,
    val isAddingVehicle: Boolean = false,
    val distanceMeters: Double? = null,
    val isLocating: Boolean = false,
    val errorMessage: String? = null,
    val accuracyWarning: String? = null,
    val activeVehicleHistory: List<ParkingHistoryEntry> = emptyList(),
    val bluetoothLinks: Map<String, String> = emptyMap(),
    /** null = no park server configured. */
    val isSyncSignedIn: Boolean? = null
) {
    val savedSpot: ParkingSpot? get() = vehicles.find { it.id == activeVehicleId }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ParkingViewModel(
    private val parkingStore: ParkingStore,
    private val locationProvider: LocationProvider,
    private val sync: ParkingSync? = null,
    private val nowMillis: () -> Long = System::currentTimeMillis
) : ViewModel() {
    private val _uiState = MutableStateFlow(ParkingUiState())
    val uiState: StateFlow<ParkingUiState> = _uiState

    private var locationUpdatesJob: Job? = null

    init {
        viewModelScope.launch {
            parkingStore.vehicles.collect { vehicles ->
                _uiState.update { it.copy(vehicles = vehicles).withCalculatedDistance() }
            }
        }
        viewModelScope.launch {
            parkingStore.activeVehicleId.collect { id ->
                _uiState.update { it.copy(activeVehicleId = id).withCalculatedDistance() }
            }
        }
        viewModelScope.launch {
            parkingStore.activeVehicleId
                .flatMapLatest { id -> id?.let(parkingStore::historyFor) ?: flowOf(emptyList()) }
                .collect { history ->
                    _uiState.update { it.copy(activeVehicleHistory = history) }
                }
        }
        viewModelScope.launch {
            parkingStore.bluetoothLinks.collect { links ->
                _uiState.update { it.copy(bluetoothLinks = links) }
            }
        }
        sync?.let { sync ->
            viewModelScope.launch {
                sync.isSignedIn.collect { signedIn -> _uiState.update { it.copy(isSyncSignedIn = signedIn) } }
            }
        }
    }

    fun signIn(deviceName: String, openBrowser: (String) -> Unit) {
        val sync = sync ?: return
        viewModelScope.launch { openBrowser(sync.loginUrl(deviceName)) }
    }

    fun completeSignIn(code: String) {
        val sync = sync ?: return
        viewModelScope.launch {
            runCatching { sync.completeLogin(code) }
                .onSuccess { syncWithServer() }
                .onFailure { _uiState.update { it.copy(errorMessage = "Sign-in to the park server failed. Try again.") } }
        }
    }

    /** Pull the spot the phone saved in the background / on another device; retry failed uploads. */
    fun syncWithServer() {
        val sync = sync ?: return
        viewModelScope.launch { runCatching { sync.sync(parkingStore) } }
    }

    fun linkCarBluetooth(vehicleId: String, address: String?) {
        viewModelScope.launch { parkingStore.setBluetoothLink(vehicleId, address) }
    }

    private suspend fun saveAndUpload(spot: ParkingSpot, activate: Boolean = true) {
        parkingStore.save(spot, activate)
        val sync = sync ?: return
        // Upload what was stored (the store may merge notes); a failure is retried by syncWithServer().
        viewModelScope.launch {
            runCatching { parkingStore.vehicles.first().find { it.id == spot.id }?.let { sync.push(it) } }
        }
    }

    fun refreshPermission(hasPermission: Boolean) {
        _uiState.update {
            it.copy(
                permissionState = if (hasPermission) PermissionState.Granted else PermissionState.Denied,
                errorMessage = if (hasPermission) null else it.errorMessage
            )
        }

        if (hasPermission) {
            startLocationUpdates()
        } else {
            locationUpdatesJob?.cancel()
            locationUpdatesJob = null
        }
    }

    fun addVehicle() {
        _uiState.update { it.copy(isAddingVehicle = true, errorMessage = null, accuracyWarning = null) }
    }

    fun cancelAddingVehicle() {
        _uiState.update { it.copy(isAddingVehicle = false) }
    }

    fun selectVehicle(id: String) {
        viewModelScope.launch { parkingStore.setActive(id) }
    }

    fun updateVehicleDetails(id: String, name: String, notes: String?) {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return
        val spot = _uiState.value.vehicles.find { it.id == id } ?: return
        viewModelScope.launch {
            saveAndUpload(
                spot.copy(name = trimmedName, notes = notes?.trim()?.takeIf { it.isNotEmpty() }),
                activate = false
            )
        }
    }

    fun restoreHistorySpot(entry: ParkingHistoryEntry) {
        val vehicle = _uiState.value.vehicles.find { it.id == entry.vehicleId } ?: return
        viewModelScope.launch {
            saveAndUpload(
                vehicle.copy(
                    lat = entry.lat,
                    lng = entry.lng,
                    accuracyMeters = entry.accuracyMeters,
                    savedAtMillis = nowMillis(),
                    notes = entry.notes
                ),
                activate = true
            )
        }
    }

    fun deleteHistoryEntry(entry: ParkingHistoryEntry) {
        viewModelScope.launch { parkingStore.removeHistoryEntry(entry) }
    }

    fun parkHere() {
        if (_uiState.value.permissionState != PermissionState.Granted) {
            _uiState.update {
                it.copy(errorMessage = "Location permission is needed to save your parked spot.")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(isLocating = true, errorMessage = null, accuracyWarning = null)
            }

            runCatching { locationProvider.getCurrentLocation() }
                .onSuccess { location ->
                    val spot = buildSpot(lat = location.lat, lng = location.lng, accuracyMeters = location.accuracyMeters)
                    saveAndUpload(spot)
                    _uiState.update {
                        it.copy(
                            currentLocation = location,
                            isLocating = false,
                            isAddingVehicle = false,
                            accuracyWarning = location.accuracyWarning()
                        ).withCalculatedDistance()
                    }
                }
                .onFailure {
                    _uiState.update { current ->
                        current.copy(
                            isLocating = false,
                            errorMessage = "Could not get your current location. Try again outside or near a window."
                        )
                    }
                }
        }
    }

    fun setManualSpot(lat: Double, lng: Double) {
        viewModelScope.launch {
            val spot = buildSpot(lat = lat, lng = lng, accuracyMeters = null)
            saveAndUpload(spot)
            _uiState.update {
                it.copy(
                    isLocating = false,
                    isAddingVehicle = false,
                    errorMessage = null,
                    accuracyWarning = null
                ).withCalculatedDistance()
            }
        }
    }

    fun clearSpot() {
        viewModelScope.launch {
            val id = _uiState.value.activeVehicleId ?: return@launch
            parkingStore.remove(id)
            sync?.let { launch { runCatching { it.delete(id) } } }
            _uiState.update {
                it.copy(errorMessage = null, accuracyWarning = null).withCalculatedDistance()
            }
        }
    }

    private fun buildSpot(lat: Double, lng: Double, accuracyMeters: Float?): ParkingSpot {
        val state = _uiState.value
        val existing = state.vehicles.find { it.id == state.activeVehicleId }
        val reuseExisting = existing != null && !state.isAddingVehicle
        return ParkingSpot(
            id = if (reuseExisting) existing!!.id else "vehicle-${nowMillis()}",
            name = if (reuseExisting) existing!!.name else nextVehicleName(state.vehicles),
            lat = lat,
            lng = lng,
            accuracyMeters = accuracyMeters,
            savedAtMillis = nowMillis(),
            notes = if (reuseExisting) existing!!.notes else null
        )
    }

    private fun nextVehicleName(vehicles: List<ParkingSpot>): String {
        val used = vehicles.mapNotNull { it.name.removePrefix("Car ").toIntOrNull() }.toSet()
        var number = 1
        while (number in used) number++
        return "Car $number"
    }

    private fun startLocationUpdates() {
        if (locationUpdatesJob?.isActive == true) return

        locationUpdatesJob = viewModelScope.launch {
            locationProvider.locationUpdates()
                .catch {
                    _uiState.update { current ->
                        current.copy(errorMessage = "Current location is unavailable right now.")
                    }
                }
                .collect { location ->
                    _uiState.update { current ->
                        current.copy(currentLocation = location).withCalculatedDistance()
                    }
                }
        }
    }

    private fun ParkingUiState.withCalculatedDistance(): ParkingUiState {
        val current = currentLocation
        val spot = savedSpot
        return copy(
            distanceMeters = if (current != null && spot != null) {
                distanceMeters(
                    fromLat = current.lat,
                    fromLng = current.lng,
                    toLat = spot.lat,
                    toLng = spot.lng
                )
            } else {
                null
            }
        )
    }

    private fun LocationSnapshot.accuracyWarning(): String? {
        val accuracy = accuracyMeters ?: return null
        return if (accuracy > POOR_ACCURACY_THRESHOLD_METERS) {
            "Saved with about ${accuracy.roundToInt()} m GPS accuracy."
        } else {
            null
        }
    }

    private companion object {
        const val POOR_ACCURACY_THRESHOLD_METERS = 75f
    }
}
