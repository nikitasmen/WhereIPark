package com.whereipark.app.util

import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

fun distanceMeters(
    fromLat: Double,
    fromLng: Double,
    toLat: Double,
    toLng: Double
): Double {
    val fromLatRadians = Math.toRadians(fromLat)
    val toLatRadians = Math.toRadians(toLat)
    val deltaLat = Math.toRadians(toLat - fromLat)
    val deltaLng = Math.toRadians(toLng - fromLng)

    val a = sin(deltaLat / 2) * sin(deltaLat / 2) +
        cos(fromLatRadians) * cos(toLatRadians) *
        sin(deltaLng / 2) * sin(deltaLng / 2)
    val c = 2 * atan2(sqrt(a), sqrt(1 - a))
    return EARTH_RADIUS_METERS * c
}

fun formatDistance(meters: Double?): String {
    if (meters == null) return "Distance unavailable"

    return if (meters < 1_000) {
        "${meters.roundToInt()} m away"
    } else {
        String.format(Locale.getDefault(), "%.1f km away", meters / 1_000)
    }
}

private const val EARTH_RADIUS_METERS = 6_371_000.0
