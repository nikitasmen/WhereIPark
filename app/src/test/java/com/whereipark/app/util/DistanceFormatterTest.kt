package com.whereipark.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DistanceFormatterTest {
    @Test
    fun distanceMeters_returnsZeroForSamePoint() {
        val distance = distanceMeters(
            fromLat = 37.4219983,
            fromLng = -122.084,
            toLat = 37.4219983,
            toLng = -122.084
        )

        assertEquals(0.0, distance, 0.001)
    }

    @Test
    fun distanceMeters_returnsExpectedApproximateDistance() {
        val distance = distanceMeters(
            fromLat = 37.4219983,
            fromLng = -122.084,
            toLat = 37.4229983,
            toLng = -122.084
        )

        assertTrue(distance in 110.0..112.0)
    }

    @Test
    fun formatDistance_formatsMetersAndKilometers() {
        assertEquals("42 m away", formatDistance(42.2))
        assertEquals("1.5 km away", formatDistance(1_520.0))
        assertEquals("Distance unavailable", formatDistance(null))
    }
}
