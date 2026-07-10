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
}
