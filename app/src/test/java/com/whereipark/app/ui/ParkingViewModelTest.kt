package com.whereipark.app.ui

import com.whereipark.app.data.ParkingSpot
import com.whereipark.app.data.ParkingStore
import com.whereipark.app.location.LocationProvider
import com.whereipark.app.location.LocationSnapshot
import com.whereipark.app.location.LocationUnavailableException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ParkingViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun parkHereWithoutPermissionShowsError() = runTest {
        val viewModel = ParkingViewModel(
            parkingStore = FakeParkingStore(),
            locationProvider = FakeLocationProvider()
        )

        viewModel.parkHere()

        assertTrue(viewModel.uiState.value.errorMessage!!.contains("permission"))
    }

    @Test
    fun parkHereSavesCurrentLocationAsFirstVehicle() = runTest {
        val store = FakeParkingStore()
        val location = LocationSnapshot(
            lat = 37.4219983,
            lng = -122.084,
            accuracyMeters = 12f,
            timestampMillis = 100L
        )
        val viewModel = ParkingViewModel(
            parkingStore = store,
            locationProvider = FakeLocationProvider(currentLocation = location),
            nowMillis = { 1_234L }
        )

        viewModel.refreshPermission(true)
        viewModel.parkHere()

        assertEquals(
            ParkingSpot(
                id = "vehicle-1234",
                name = "Car 1",
                lat = location.lat,
                lng = location.lng,
                accuracyMeters = location.accuracyMeters,
                savedAtMillis = 1_234L
            ),
            store.vehiclesFlow.value.single()
        )
        assertFalse(viewModel.uiState.value.isLocating)
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun parkHereWithPoorAccuracyShowsWarning() = runTest {
        val location = LocationSnapshot(
            lat = 37.4219983,
            lng = -122.084,
            accuracyMeters = 120f,
            timestampMillis = 100L
        )
        val viewModel = ParkingViewModel(
            parkingStore = FakeParkingStore(),
            locationProvider = FakeLocationProvider(currentLocation = location),
            nowMillis = { 1_234L }
        )

        viewModel.refreshPermission(true)
        viewModel.parkHere()

        assertNotNull(viewModel.uiState.value.accuracyWarning)
    }

    @Test
    fun setManualSpotSavesWithoutLocationPermission() = runTest {
        val store = FakeParkingStore()
        val viewModel = ParkingViewModel(
            parkingStore = store,
            locationProvider = FakeLocationProvider(),
            nowMillis = { 2_468L }
        )

        viewModel.setManualSpot(lat = 40.7128, lng = -74.0060)

        assertEquals(
            ParkingSpot(
                id = "vehicle-2468",
                name = "Car 1",
                lat = 40.7128,
                lng = -74.0060,
                accuracyMeters = null,
                savedAtMillis = 2_468L
            ),
            store.vehiclesFlow.value.single()
        )
        assertNull(viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.accuracyWarning)
    }

    @Test
    fun clearSpotRemovesActiveVehicle() = runTest {
        val existing = ParkingSpot(
            id = "vehicle-1",
            name = "Car 1",
            lat = 37.4219983,
            lng = -122.084,
            accuracyMeters = 10f,
            savedAtMillis = 1_234L
        )
        val store = FakeParkingStore(initialVehicles = listOf(existing), initialActiveId = "vehicle-1")
        val viewModel = ParkingViewModel(
            parkingStore = store,
            locationProvider = FakeLocationProvider()
        )

        viewModel.clearSpot()

        assertTrue(store.vehiclesFlow.value.isEmpty())
        assertNull(viewModel.uiState.value.savedSpot)
    }

    @Test
    fun addVehicleThenParkHereAddsSecondVehicleWithoutReplacingFirst() = runTest {
        val existing = ParkingSpot(
            id = "vehicle-1",
            name = "Car 1",
            lat = 37.4219983,
            lng = -122.084,
            accuracyMeters = null,
            savedAtMillis = 1_000L
        )
        val store = FakeParkingStore(initialVehicles = listOf(existing), initialActiveId = "vehicle-1")
        val location = LocationSnapshot(
            lat = 40.7128,
            lng = -74.0060,
            accuracyMeters = 5f,
            timestampMillis = 200L
        )
        val viewModel = ParkingViewModel(
            parkingStore = store,
            locationProvider = FakeLocationProvider(currentLocation = location),
            nowMillis = { 2_000L }
        )

        viewModel.refreshPermission(true)
        viewModel.addVehicle()
        viewModel.parkHere()

        assertEquals(2, store.vehiclesFlow.value.size)
        assertEquals(existing, store.vehiclesFlow.value.first())
        assertEquals("Car 2", store.vehiclesFlow.value.last().name)
        assertFalse(viewModel.uiState.value.isAddingVehicle)
    }

    @Test
    fun locationFailureStopsLoadingAndShowsError() = runTest {
        val viewModel = ParkingViewModel(
            parkingStore = FakeParkingStore(),
            locationProvider = FakeLocationProvider(
                currentLocationError = LocationUnavailableException("No fix")
            )
        )

        viewModel.refreshPermission(true)
        viewModel.parkHere()

        assertFalse(viewModel.uiState.value.isLocating)
        assertNotNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun updateVehicleDetailsSetsNameAndNotesWithoutChangingActiveVehicle() = runTest {
        val existing = ParkingSpot(
            id = "vehicle-1",
            name = "Car 1",
            lat = 37.4219983,
            lng = -122.084,
            accuracyMeters = null,
            savedAtMillis = 1_234L
        )
        val store = FakeParkingStore(initialVehicles = listOf(existing), initialActiveId = "vehicle-1")
        val viewModel = ParkingViewModel(parkingStore = store, locationProvider = FakeLocationProvider())

        viewModel.updateVehicleDetails("vehicle-1", "My Car", "Level 3, row B")

        val updated = store.vehiclesFlow.value.single()
        assertEquals("My Car", updated.name)
        assertEquals("Level 3, row B", updated.notes)
        assertEquals("vehicle-1", store.activeIdFlow.value)
    }

    @Test
    fun reparkingSameVehiclePreservesNotes() = runTest {
        val existing = ParkingSpot(
            id = "vehicle-1",
            name = "Car 1",
            lat = 37.4219983,
            lng = -122.084,
            accuracyMeters = null,
            savedAtMillis = 1_234L,
            notes = "Level 3, row B"
        )
        val store = FakeParkingStore(initialVehicles = listOf(existing), initialActiveId = "vehicle-1")
        val viewModel = ParkingViewModel(
            parkingStore = store,
            locationProvider = FakeLocationProvider(
                currentLocation = LocationSnapshot(lat = 1.0, lng = 2.0, accuracyMeters = 5f, timestampMillis = 200L)
            ),
            nowMillis = { 2_000L }
        )

        viewModel.refreshPermission(true)
        viewModel.parkHere()

        assertEquals("Level 3, row B", store.vehiclesFlow.value.single().notes)
    }
}

private class FakeParkingStore(
    initialVehicles: List<ParkingSpot> = emptyList(),
    initialActiveId: String? = initialVehicles.lastOrNull()?.id
) : ParkingStore {
    val vehiclesFlow: MutableStateFlow<List<ParkingSpot>> = MutableStateFlow(initialVehicles)
    val activeIdFlow: MutableStateFlow<String?> = MutableStateFlow(initialActiveId)

    override val vehicles: Flow<List<ParkingSpot>> get() = vehiclesFlow
    override val activeVehicleId: Flow<String?> get() = activeIdFlow

    override suspend fun save(spot: ParkingSpot, activate: Boolean) {
        vehiclesFlow.update { current ->
            if (current.any { it.id == spot.id }) {
                current.map { if (it.id == spot.id) spot else it }
            } else {
                current + spot
            }
        }
        if (activate) activeIdFlow.update { spot.id }
    }

    override suspend fun remove(id: String) {
        vehiclesFlow.update { current -> current.filterNot { it.id == id } }
        activeIdFlow.update { current -> if (current == id) vehiclesFlow.value.lastOrNull()?.id else current }
    }

    override fun historyFor(vehicleId: String): Flow<List<com.whereipark.app.data.ParkingHistoryEntry>> =
        MutableStateFlow(emptyList())

    override suspend fun setActive(id: String) {
        activeIdFlow.update { id }
    }

    override suspend fun removeHistoryEntry(entry: com.whereipark.app.data.ParkingHistoryEntry) {}

    override val bluetoothLinks: Flow<Map<String, String>> = MutableStateFlow(emptyMap())

    override suspend fun setBluetoothLink(vehicleId: String, address: String?) {}
}

private class FakeLocationProvider(
    private val currentLocation: LocationSnapshot = LocationSnapshot(
        lat = 37.4219983,
        lng = -122.084,
        accuracyMeters = 10f,
        timestampMillis = 100L
    ),
    private val currentLocationError: Throwable? = null,
    private val updates: Flow<LocationSnapshot> = emptyFlow()
) : LocationProvider {
    override fun locationUpdates(): Flow<LocationSnapshot> = updates

    override suspend fun getCurrentLocation(timeoutMillis: Long): LocationSnapshot {
        currentLocationError?.let { throw it }
        return currentLocation
    }
}
