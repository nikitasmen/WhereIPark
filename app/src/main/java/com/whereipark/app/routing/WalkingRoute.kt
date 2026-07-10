package com.whereipark.app.routing

import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.osmdroid.util.GeoPoint

class WalkingRouteUnavailableException(message: String) : Exception(message)

private const val VALHALLA_ROUTE_URL = "https://valhalla1.openstreetmap.de/route"

suspend fun fetchWalkingRoute(
    fromLat: Double,
    fromLng: Double,
    toLat: Double,
    toLng: Double
): List<GeoPoint> = withContext(Dispatchers.IO) {
    val requestBody = """
        {"locations":[{"lat":$fromLat,"lon":$fromLng},{"lat":$toLat,"lon":$toLng}],"costing":"pedestrian"}
    """.trimIndent()

    val connection = URL(VALHALLA_ROUTE_URL).openConnection() as HttpURLConnection
    try {
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000

        OutputStreamWriter(connection.outputStream).use { it.write(requestBody) }

        if (connection.responseCode != HttpURLConnection.HTTP_OK) {
            throw WalkingRouteUnavailableException("Routing service returned ${connection.responseCode}")
        }

        val responseText = connection.inputStream.bufferedReader().use { it.readText() }
        val shape = JSONObject(responseText)
            .getJSONObject("trip")
            .getJSONArray("legs")
            .getJSONObject(0)
            .getString("shape")

        decodePolyline6(shape)
    } finally {
        connection.disconnect()
    }
}

internal fun decodePolyline6(encoded: String): List<GeoPoint> {
    val points = mutableListOf<GeoPoint>()
    var index = 0
    var lat = 0
    var lng = 0

    while (index < encoded.length) {
        var shift = 0
        var result = 0
        var byte: Int
        do {
            byte = encoded[index++].code - 63
            result = result or ((byte and 0x1f) shl shift)
            shift += 5
        } while (byte >= 0x20)
        lat += if (result and 1 != 0) (result shr 1).inv() else result shr 1

        shift = 0
        result = 0
        do {
            byte = encoded[index++].code - 63
            result = result or ((byte and 0x1f) shl shift)
            shift += 5
        } while (byte >= 0x20)
        lng += if (result and 1 != 0) (result shr 1).inv() else result shr 1

        points.add(GeoPoint(lat / 1e6, lng / 1e6))
    }
    return points
}
