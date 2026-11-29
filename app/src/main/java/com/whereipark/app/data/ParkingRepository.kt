package com.whereipark.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface ParkingStore {
    val vehicles: Flow<List<ParkingSpot>>
    val activeVehicleId: Flow<String?>

    suspend fun save(spot: ParkingSpot, activate: Boolean = true)
    suspend fun remove(id: String)
    suspend fun setActive(id: String)
    fun historyFor(vehicleId: String): Flow<List<ParkingHistoryEntry>>
    suspend fun removeHistoryEntry(entry: ParkingHistoryEntry)

    /** Car Bluetooth address -> vehicle id. */
    val bluetoothLinks: Flow<Map<String, String>>
    /** One car device per vehicle; null unlinks. */
    suspend fun setBluetoothLink(vehicleId: String, address: String?)
}

private val Context.parkingDataStore by preferencesDataStore(name = "parking_spot")

class ParkingRepository(
    private val dataStore: DataStore<Preferences>
) : ParkingStore {
    override val vehicles: Flow<List<ParkingSpot>> = dataStore.data.map { preferences ->
        preferences[VEHICLES]?.let(::decodeVehicles) ?: emptyList()
    }

    override val activeVehicleId: Flow<String?> = dataStore.data.map { it[ACTIVE_VEHICLE_ID] }

    override suspend fun save(spot: ParkingSpot, activate: Boolean) {
        dataStore.edit { preferences ->
            val vehicles = preferences[VEHICLES]?.let(::decodeVehicles) ?: emptyList()
            val previous = vehicles.find { it.id == spot.id }
            val locationChanged = previous != null && (previous.lat != spot.lat || previous.lng != spot.lng)
            val notesToKeep = if (locationChanged) spot.notes else (spot.notes ?: previous?.notes)
            val spotToSave = spot.copy(notes = notesToKeep)
            val updated = if (previous != null) {
                vehicles.map { if (it.id == spot.id) spotToSave else it }
            } else {
                vehicles + spotToSave
            }
            preferences[VEHICLES] = encodeVehicles(updated)
            if (activate) preferences[ACTIVE_VEHICLE_ID] = spot.id

            if (locationChanged) {
                val history = preferences[HISTORY]?.let(::decodeHistory) ?: emptyList()
                val entry = ParkingHistoryEntry(
                    vehicleId = spot.id,
                    lat = previous.lat,
                    lng = previous.lng,
                    accuracyMeters = previous.accuracyMeters,
                    savedAtMillis = previous.savedAtMillis,
                    notes = previous.notes
                )
                val existing = history.filter { it.vehicleId == spot.id }
                val forVehicle = if (existing.any { it.lat == entry.lat && it.lng == entry.lng }) {
                    existing.map { if (it.lat == entry.lat && it.lng == entry.lng) entry else it }
                } else {
                    existing + entry
                }.sortedByDescending { it.savedAtMillis }
                    .take(MAX_HISTORY_PER_VEHICLE)
                val others = history.filterNot { it.vehicleId == spot.id }
                preferences[HISTORY] = encodeHistory(others + forVehicle)
            }
        }
    }

    override suspend fun remove(id: String) {
        dataStore.edit { preferences ->
            val vehicles = preferences[VEHICLES]?.let(::decodeVehicles) ?: emptyList()
            val updated = vehicles.filterNot { it.id == id }
            preferences[VEHICLES] = encodeVehicles(updated)
            if (preferences[ACTIVE_VEHICLE_ID] == id) {
                val nextActive = updated.lastOrNull()?.id
                if (nextActive == null) {
                    preferences.remove(ACTIVE_VEHICLE_ID)
                } else {
                    preferences[ACTIVE_VEHICLE_ID] = nextActive
                }
            }
            val history = preferences[HISTORY]?.let(::decodeHistory) ?: emptyList()
            preferences[HISTORY] = encodeHistory(history.filterNot { it.vehicleId == id })
        }
    }

    override suspend fun setActive(id: String) {
        dataStore.edit { preferences -> preferences[ACTIVE_VEHICLE_ID] = id }
    }

    override fun historyFor(vehicleId: String): Flow<List<ParkingHistoryEntry>> =
        dataStore.data.map { preferences ->
            preferences[HISTORY]?.let(::decodeHistory)
                ?.filter { it.vehicleId == vehicleId }
                ?.sortedByDescending { it.savedAtMillis }
                ?: emptyList()
        }

    override suspend fun removeHistoryEntry(entry: ParkingHistoryEntry) {
        dataStore.edit { preferences ->
            val history = preferences[HISTORY]?.let(::decodeHistory) ?: emptyList()
            preferences[HISTORY] = encodeHistory(
                history.filterNot { it.vehicleId == entry.vehicleId && it.lat == entry.lat && it.lng == entry.lng && it.savedAtMillis == entry.savedAtMillis }
            )
        }
    }

    override val bluetoothLinks: Flow<Map<String, String>> = dataStore.data.map { preferences ->
        preferences[BLUETOOTH_LINKS]?.let(::decodeLinks) ?: emptyMap()
    }

    override suspend fun setBluetoothLink(vehicleId: String, address: String?) {
        dataStore.edit { preferences ->
            val links = (preferences[BLUETOOTH_LINKS]?.let(::decodeLinks) ?: emptyMap())
                .filter { (linkedAddress, linkedVehicle) -> linkedVehicle != vehicleId && linkedAddress != address }
            preferences[BLUETOOTH_LINKS] = encodeLinks(if (address == null) links else links + (address to vehicleId))
        }
    }

    companion object {
        private val BLUETOOTH_LINKS = stringPreferencesKey("bluetooth_links")
        private val VEHICLES = stringPreferencesKey("vehicles")
        private val ACTIVE_VEHICLE_ID = stringPreferencesKey("active_vehicle_id")
        private val HISTORY = stringPreferencesKey("history")

        private const val RECORD_SEPARATOR = '\u001E'
        private const val FIELD_SEPARATOR = '\u001F'

        private const val MAX_HISTORY_PER_VEHICLE = 5

        fun create(context: Context): ParkingRepository {
            return ParkingRepository(context.parkingDataStore)
        }

        private fun encodeVehicles(vehicles: List<ParkingSpot>): String =
            vehicles.joinToString(RECORD_SEPARATOR.toString()) { spot ->
                listOf(
                    spot.id,
                    spot.name,
                    spot.lat,
                    spot.lng,
                    spot.savedAtMillis,
                    spot.accuracyMeters ?: "",
                    spot.notes ?: ""
                ).joinToString(FIELD_SEPARATOR.toString())
            }

        private fun decodeVehicles(raw: String): List<ParkingSpot> =
            if (raw.isEmpty()) {
                emptyList()
            } else {
                raw.split(RECORD_SEPARATOR).mapNotNull { record ->
                    val fields = record.split(FIELD_SEPARATOR)
                    if (fields.size !in 6..7) return@mapNotNull null
                    runCatching {
                        ParkingSpot(
                            id = fields[0],
                            name = fields[1],
                            lat = fields[2].toDouble(),
                            lng = fields[3].toDouble(),
                            savedAtMillis = fields[4].toLong(),
                            accuracyMeters = fields[5].takeIf { it.isNotEmpty() }?.toFloat(),
                            notes = fields.getOrNull(6)?.takeIf { it.isNotEmpty() }
                        )
                    }.getOrNull()
                }
            }

        private fun encodeLinks(links: Map<String, String>): String =
            links.entries.joinToString(RECORD_SEPARATOR.toString()) { "${it.key}$FIELD_SEPARATOR${it.value}" }

        private fun decodeLinks(raw: String): Map<String, String> =
            if (raw.isEmpty()) emptyMap()
            else raw.split(RECORD_SEPARATOR).mapNotNull { record ->
                record.split(FIELD_SEPARATOR).takeIf { it.size == 2 }?.let { (address, vehicleId) -> address to vehicleId }
            }.toMap()

        private fun encodeHistory(entries: List<ParkingHistoryEntry>): String =
            entries.joinToString(RECORD_SEPARATOR.toString()) { entry ->
                listOf(
                    entry.vehicleId,
                    entry.lat,
                    entry.lng,
                    entry.savedAtMillis,
                    entry.accuracyMeters ?: "",
                    entry.notes ?: ""
                ).joinToString(FIELD_SEPARATOR.toString())
            }

        private fun decodeHistory(raw: String): List<ParkingHistoryEntry> =
            if (raw.isEmpty()) {
                emptyList()
            } else {
                raw.split(RECORD_SEPARATOR).mapNotNull { record ->
                    val fields = record.split(FIELD_SEPARATOR)
                    if (fields.size !in 5..6) return@mapNotNull null
                    runCatching {
                        ParkingHistoryEntry(
                            vehicleId = fields[0],
                            lat = fields[1].toDouble(),
                            lng = fields[2].toDouble(),
                            savedAtMillis = fields[3].toLong(),
                            accuracyMeters = fields[4].takeIf { it.isNotEmpty() }?.toFloat(),
                            notes = fields.getOrNull(5)?.takeIf { it.isNotEmpty() }
                        )
                    }.getOrNull()
                }
            }
    }
}
