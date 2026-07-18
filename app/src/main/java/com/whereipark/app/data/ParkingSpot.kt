package com.whereipark.app.data

data class ParkingSpot(
    val id: String,
    val name: String,
    val lat: Double,
    val lng: Double,
    val accuracyMeters: Float?,
    val savedAtMillis: Long,
    val notes: String? = null
)

data class ParkingHistoryEntry(
    val vehicleId: String,
    val lat: Double,
    val lng: Double,
    val accuracyMeters: Float?,
    val savedAtMillis: Long,
    val notes: String? = null
)
