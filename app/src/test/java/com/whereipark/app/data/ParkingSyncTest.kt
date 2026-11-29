package com.whereipark.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ParkingSyncTest {
    private fun spot(id: String, savedAt: Long) =
        ParkingSpot(id = id, name = id, lat = 0.0, lng = 0.0, accuracyMeters = null, savedAtMillis = savedAt)

    @Test
    fun newerSideWinsAndMissingSpotsFlowBothWays() {
        val local = listOf(spot("same", 5), spot("localNewer", 9), spot("remoteNewer", 1), spot("localOnly", 1))
        val remote = listOf(spot("same", 5), spot("localNewer", 2), spot("remoteNewer", 7), spot("remoteOnly", 3))

        val (toSave, toUpload) = ParkingSync.merge(local, remote)

        assertEquals(listOf("remoteNewer", "remoteOnly"), toSave.map { it.id })
        assertEquals(listOf("localNewer", "localOnly"), toUpload.map { it.id })
    }
}
