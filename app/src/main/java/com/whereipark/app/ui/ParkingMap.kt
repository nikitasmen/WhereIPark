package com.whereipark.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.whereipark.app.R
import com.whereipark.app.data.ParkingSpot
import com.whereipark.app.location.LocationSnapshot
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

enum class MapCameraTarget {
    Best,
    CurrentLocation,
    ParkedCar
}

data class MapCameraRequest(
    val target: MapCameraTarget = MapCameraTarget.Best,
    val sequence: Int = 0
)

@Immutable
data class RoutePolyline(val points: List<GeoPoint> = emptyList())

@Composable
fun ParkingMap(
    currentLocation: LocationSnapshot?,
    savedSpot: ParkingSpot?,
    cameraRequest: MapCameraRequest,
    isChoosingParkingSpot: Boolean = false,
    onParkingSpotSelected: (Double, Double) -> Unit = { _, _ -> },
    routePolyline: RoutePolyline = RoutePolyline(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapViewState = remember { mutableStateOf<MapView?>(null) }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapViewState.value?.onResume()
                Lifecycle.Event.ON_PAUSE -> mapViewState.value?.onPause()
                Lifecycle.Event.ON_DESTROY -> mapViewState.value?.onDetach()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            mapViewState.value?.onDetach()
            mapViewState.value = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = {
            MapView(context).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                controller.setZoom(DEFAULT_ZOOM)
                controller.setCenter(DEFAULT_CENTER)
                mapViewState.value = this
            }
        },
        update = { mapView ->
            org.osmdroid.views.overlay.infowindow.InfoWindow.closeAllInfoWindowsOn(mapView)
            mapView.overlays.clear()
            if (isChoosingParkingSpot) {
                mapView.addManualParkingSpotSelector(onParkingSpotSelected)
            }
            if (routePolyline.points.size >= 2) {
                mapView.addWalkingRouteLine(routePolyline.points)
            }
            currentLocation?.let { mapView.addCurrentLocationMarker(it) }
            savedSpot?.let { mapView.addParkedCarMarker(it) }
            mapView.applyCameraRequest(currentLocation, savedSpot, cameraRequest)
            mapView.invalidate()
        }
    )
}

private fun MapView.addWalkingRouteLine(routePoints: List<GeoPoint>) {
    val line = Polyline(this).apply {
        setPoints(routePoints)
        outlinePaint.color = android.graphics.Color.parseColor("#156C5B")
        outlinePaint.strokeWidth = 8f
    }
    overlays.add(line)
}

private fun MapView.addManualParkingSpotSelector(
    onParkingSpotSelected: (Double, Double) -> Unit
) {
    overlays.add(
        MapEventsOverlay(
            object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(point: GeoPoint?): Boolean {
                    return point?.let {
                        onParkingSpotSelected(it.latitude, it.longitude)
                        true
                    } ?: false
                }

                override fun longPressHelper(point: GeoPoint?): Boolean {
                    return point?.let {
                        onParkingSpotSelected(it.latitude, it.longitude)
                        true
                    } ?: false
                }
            }
        )
    )
}

private fun MapView.addCurrentLocationMarker(location: LocationSnapshot) {
    val marker = Marker(this).apply {
        position = GeoPoint(location.lat, location.lng)
        title = "You"
        icon = ContextCompat.getDrawable(context, R.drawable.ic_current_location_marker)
        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
    }
    overlays.add(marker)
}

private fun MapView.addParkedCarMarker(spot: ParkingSpot) {
    val marker = Marker(this).apply {
        position = GeoPoint(spot.lat, spot.lng)
        title = spot.notes?.takeIf { it.isNotBlank() } ?: "car"
        icon = ContextCompat.getDrawable(context, R.drawable.ic_car_marker)
        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        setOnMarkerClickListener { m, _ ->
            if (m.isInfoWindowShown) m.closeInfoWindow() else m.showInfoWindow()
            true
        }
    }
    overlays.add(marker)
}

private fun MapView.applyCameraRequest(
    currentLocation: LocationSnapshot?,
    savedSpot: ParkingSpot?,
    cameraRequest: MapCameraRequest
) {
    if (getTag(R.id.map_camera_sequence) == cameraRequest.sequence) return

    val target = when (cameraRequest.target) {
        MapCameraTarget.CurrentLocation -> currentLocation?.let { GeoPoint(it.lat, it.lng) }
        MapCameraTarget.ParkedCar -> savedSpot?.let { GeoPoint(it.lat, it.lng) }
        MapCameraTarget.Best -> savedSpot?.let { GeoPoint(it.lat, it.lng) }
            ?: currentLocation?.let { GeoPoint(it.lat, it.lng) }
    }

    target?.let {
        controller.setZoom(FOCUSED_ZOOM)
        controller.animateTo(it)
        setTag(R.id.map_camera_sequence, cameraRequest.sequence)
    }
}

private val DEFAULT_CENTER = GeoPoint(0.0, 0.0)
private const val DEFAULT_ZOOM = 3.0
private const val FOCUSED_ZOOM = 17.0
