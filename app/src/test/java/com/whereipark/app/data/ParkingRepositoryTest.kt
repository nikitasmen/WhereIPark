package com.whereipark.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ParkingRepositoryTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun TestScope.newDataStore(): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        scope = backgroundScope,
        produceFile = { File(temporaryFolder.root, "parking_${System.nanoTime()}.preferences_pb") }
    )

    @Test
    fun saveLoadAndRemoveVehicle() = runTest {
        val repository = ParkingRepository(newDataStore())
        val spot = ParkingSpot(
            id = "vehicle-1",
            name = "Car 1",
            lat = 37.4219983,
            lng = -122.084,
            accuracyMeters = 8.5f,
            savedAtMillis = 1_234L
        )

        assertEquals(emptyList<ParkingSpot>(), repository.vehicles.first())
        assertNull(repository.activeVehicleId.first())

        repository.save(spot)

        assertEquals(listOf(spot), repository.vehicles.first())
        assertEquals("vehicle-1", repository.activeVehicleId.first())

        repository.remove("vehicle-1")

        assertEquals(emptyList<ParkingSpot>(), repository.vehicles.first())
        assertNull(repository.activeVehicleId.first())
    }

    @Test
    fun trackMultipleVehiclesAndSwitchActive() = runTest {
        val repository = ParkingRepository(newDataStore())
        val car1 = ParkingSpot(
            id = "vehicle-1",
            name = "Car 1",
            lat = 37.4219983,
            lng = -122.084,
            accuracyMeters = null,
            savedAtMillis = 1_000L
        )
        val car2 = ParkingSpot(
            id = "vehicle-2",
            name = "Car 2",
            lat = 40.7128,
            lng = -74.0060,
            accuracyMeters = null,
            savedAtMillis = 2_000L
        )

        repository.save(car1)
        repository.save(car2)

        assertEquals(listOf(car1, car2), repository.vehicles.first())
        assertEquals("vehicle-2", repository.activeVehicleId.first())

        repository.setActive("vehicle-1")
        assertEquals("vehicle-1", repository.activeVehicleId.first())

        repository.remove("vehicle-1")
        assertEquals(listOf(car2), repository.vehicles.first())
        assertEquals("vehicle-2", repository.activeVehicleId.first())
    }

    @Test
    fun reparkingSameVehicleKeepsHistoryAndVehicleOrder() = runTest {
        val repository = ParkingRepository(newDataStore())
        val original = ParkingSpot(
            id = "vehicle-1",
            name = "Car 1",
            lat = 37.4219983,
            lng = -122.084,
            accuracyMeters = null,
            savedAtMillis = 1_000L
        )
        val other = ParkingSpot(
            id = "vehicle-2",
            name = "Car 2",
            lat = 40.7128,
            lng = -74.0060,
            accuracyMeters = null,
            savedAtMillis = 1_500L
        )
        val movedSpot = original.copy(lat = 10.0, lng = 20.0, savedAtMillis = 2_000L)

        repository.save(original)
        repository.save(other)
        repository.save(movedSpot)

        assertEquals(listOf(movedSpot, other), repository.vehicles.first())
        assertEquals(
            listOf(37.4219983 to -122.084),
            repository.historyFor("vehicle-1").first().map { it.lat to it.lng }
        )
        assertEquals(emptyList<Any>(), repository.historyFor("vehicle-2").first())

        repository.remove("vehicle-1")
        assertEquals(emptyList<Any>(), repository.historyFor("vehicle-1").first())
    }

    @Test
    fun removeHistoryEntry_removesExactEntry() = runTest {
        val repository = ParkingRepository(newDataStore())
        val spot = ParkingSpot("v1", "Car 1", lat = 1.0, lng = 1.0, accuracyMeters = null, savedAtMillis = 100L)
        repository.save(spot)
        repository.save(spot.copy(lat = 2.0, lng = 2.0, savedAtMillis = 200L))

        val history = repository.historyFor("v1").first()
        assertEquals(1, history.size)

        repository.removeHistoryEntry(history.single())

        assertTrue(repository.historyFor("v1").first().isEmpty())
    }

    @Test
    fun removeHistoryEntry_leavesOtherEntriesForSameVehicle() = runTest {
        val repository = ParkingRepository(newDataStore())
        val base = ParkingSpot("v1", "Car 1", lat = 0.0, lng = 0.0, accuracyMeters = null, savedAtMillis = 100L)
        repository.save(base.copy(lat = 1.0, lng = 1.0, savedAtMillis = 100L))
        repository.save(base.copy(lat = 2.0, lng = 2.0, savedAtMillis = 200L)) // (1,1) → history
        repository.save(base.copy(lat = 3.0, lng = 3.0, savedAtMillis = 300L)) // (2,2) → history

        val history = repository.historyFor("v1").first()
        assertEquals(2, history.size)

        val entryToDelete = history.first { it.lat == 1.0 }
        repository.removeHistoryEntry(entryToDelete)

        val remaining = repository.historyFor("v1").first()
        assertEquals(1, remaining.size)
        assertEquals(2.0, remaining.single().lat, 0.0)
    }

    @Test
    fun removeHistoryEntry_leavesOtherVehiclesUntouched() = runTest {
        val repository = ParkingRepository(newDataStore())
        val v1 = ParkingSpot("v1", "Car 1", lat = 1.0, lng = 1.0, accuracyMeters = null, savedAtMillis = 100L)
        val v2 = ParkingSpot("v2", "Car 2", lat = 5.0, lng = 5.0, accuracyMeters = null, savedAtMillis = 100L)
        repository.save(v1)
        repository.save(v1.copy(lat = 2.0, lng = 2.0, savedAtMillis = 200L)) // v1 (1,1) → history
        repository.save(v2)
        repository.save(v2.copy(lat = 6.0, lng = 6.0, savedAtMillis = 200L)) // v2 (5,5) → history

        val v1Entry = repository.historyFor("v1").first().single()
        repository.removeHistoryEntry(v1Entry)

        assertTrue(repository.historyFor("v1").first().isEmpty())
        assertEquals(1, repository.historyFor("v2").first().size)
    }

    @Test
    fun bluetoothLinkIsOneDevicePerVehicle() = runTest {
        val repository = ParkingRepository(newDataStore())

        repository.setBluetoothLink("vehicle-1", "AA:AA")
        repository.setBluetoothLink("vehicle-2", "BB:BB")
        repository.setBluetoothLink("vehicle-1", "CC:CC") // relink replaces the old device
        assertEquals(mapOf("BB:BB" to "vehicle-2", "CC:CC" to "vehicle-1"), repository.bluetoothLinks.first())

        repository.setBluetoothLink("vehicle-2", "CC:CC") // a device belongs to one vehicle
        assertEquals(mapOf("CC:CC" to "vehicle-2"), repository.bluetoothLinks.first())

        repository.setBluetoothLink("vehicle-2", null)
        assertEquals(emptyMap<String, String>(), repository.bluetoothLinks.first())
    }
}
