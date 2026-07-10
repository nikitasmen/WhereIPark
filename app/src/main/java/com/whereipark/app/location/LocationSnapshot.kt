package com.whereipark.app.location

data class LocationSnapshot(
    val lat: Double,
    val lng: Double,
    val accuracyMeters: Float?,
    val timestampMillis: Long
)
