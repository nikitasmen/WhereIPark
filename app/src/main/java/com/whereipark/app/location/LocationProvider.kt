package com.whereipark.app.location

import kotlinx.coroutines.flow.Flow

interface LocationProvider {
    fun locationUpdates(): Flow<LocationSnapshot>

    suspend fun getCurrentLocation(timeoutMillis: Long = 10_000L): LocationSnapshot
}

class LocationUnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)
