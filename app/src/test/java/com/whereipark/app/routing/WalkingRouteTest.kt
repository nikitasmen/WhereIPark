package com.whereipark.app.routing

import org.junit.Assert.assertEquals
import org.junit.Test
import org.osmdroid.util.GeoPoint

class WalkingRouteTest {
    @Test
    fun decodesMultiPointPolyline6WithPositiveAndNegativeDeltas() {
        // Hand-encoded per the standard polyline algorithm at precision 1e6:
        // point 1: lat delta +1 -> 'A', lng delta 0 -> '?'
        // point 2: lat delta -1 -> '@', lng delta +1 -> 'A'
        val points = decodePolyline6("A?@A")

        assertEquals(2, points.size)
        assertEquals(0.000001, points[0].latitude, 1e-9)
        assertEquals(0.0, points[0].longitude, 1e-9)
        assertEquals(0.0, points[1].latitude, 1e-9)
        assertEquals(0.000001, points[1].longitude, 1e-9)
    }

    @Test
    fun decodesEmptyStringAsNoPoints() {
        assertEquals(emptyList<GeoPoint>(), decodePolyline6(""))
    }
}
