package com.whereipark.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whereipark.app.data.ParkingHistoryEntry
import com.whereipark.app.data.ParkingSpot
import com.whereipark.app.routing.fetchWalkingRoute
import com.whereipark.app.util.formatDistance
import java.text.DateFormat
import kotlin.math.roundToInt
import java.util.Date
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.osmdroid.util.GeoPoint

private val RoutePolylineSaver = Saver<RoutePolyline, DoubleArray>(
    save = { state ->
        DoubleArray(state.points.size * 2) { i ->
            val point = state.points[i / 2]
            if (i % 2 == 0) point.latitude else point.longitude
        }
    },
    restore = { encoded ->
        RoutePolyline(encoded.toList().chunked(2).map { (lat, lng) -> GeoPoint(lat, lng) })
    }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParkingScreen(
    uiState: ParkingUiState,
    onRequestPermission: () -> Unit,
    onParkHere: () -> Unit,
    onSetManualSpot: (Double, Double) -> Unit,
    onClearSpot: () -> Unit,
    onSelectVehicle: (String) -> Unit,
    onAddVehicle: () -> Unit,
    onCancelAddingVehicle: () -> Unit,
    onUpdateVehicleDetails: (String, String, String?) -> Unit,
    onRestoreHistorySpot: (ParkingHistoryEntry) -> Unit,
    onDeleteHistoryEntry: (ParkingHistoryEntry) -> Unit,
    modifier: Modifier = Modifier,
    onLinkCarBluetooth: (String, String?) -> Unit = { _, _ -> },
    onSignIn: () -> Unit = {},
    availableUpdate: String? = null,
    onInstallUpdate: () -> Unit = {},
    mapContent: @Composable BoxScope.(
        MapCameraRequest,
        Boolean,
        (Double, Double) -> Unit,
        RoutePolyline
    ) -> Unit = { cameraRequest, isChoosingParkingSpot, onParkingSpotSelected, routePolyline ->
        ParkingMap(
            currentLocation = uiState.currentLocation,
            savedSpot = uiState.savedSpot,
            cameraRequest = cameraRequest,
            isChoosingParkingSpot = isChoosingParkingSpot,
            onParkingSpotSelected = onParkingSpotSelected,
            routePolyline = routePolyline,
            modifier = Modifier.fillMaxSize()
        )
    }
) {
    val scaffoldState = rememberBottomSheetScaffoldState(
        bottomSheetState = rememberStandardBottomSheetState(
            initialValue = SheetValue.PartiallyExpanded,
            skipHiddenState = false
        )
    )
    var cameraRequest by remember { mutableStateOf(MapCameraRequest()) }
    var isChoosingParkingSpot by remember { mutableStateOf(false) }
    var routePolyline by rememberSaveable(stateSaver = RoutePolylineSaver) { mutableStateOf(RoutePolyline()) }
    var isFetchingRoute by rememberSaveable { mutableStateOf(false) }
    var routeError by rememberSaveable { mutableStateOf<String?>(null) }
    var routeJob by remember { mutableStateOf<Job?>(null) }
    val coroutineScope = rememberCoroutineScope()

    fun requestCamera(target: MapCameraTarget) {
        cameraRequest = MapCameraRequest(
            target = target,
            sequence = cameraRequest.sequence + 1
        )
    }

    fun toggleManualSpotSelection() {
        isChoosingParkingSpot = !isChoosingParkingSpot
        if (isChoosingParkingSpot) {
            requestCamera(MapCameraTarget.Best)
        }
    }

    fun setManualSpot(lat: Double, lng: Double) {
        isChoosingParkingSpot = false
        onSetManualSpot(lat, lng)
    }

    fun startNavigation() {
        val spot = uiState.savedSpot ?: return
        val current = uiState.currentLocation ?: run {
            routeError = "Waiting for your current location."
            return
        }
        routeJob?.cancel()
        routeJob = coroutineScope.launch {
            isFetchingRoute = true
            routeError = null
            runCatching { fetchWalkingRoute(current.lat, current.lng, spot.lat, spot.lng) }
                .onSuccess { points ->
                    routePolyline = RoutePolyline(points)
                    isFetchingRoute = false
                    requestCamera(MapCameraTarget.Best)
                }
                .onFailure {
                    isFetchingRoute = false
                    routeError = "Could not get walking directions. Check your connection."
                }
        }
    }

    LaunchedEffect(uiState.activeVehicleId, uiState.savedSpot?.lat, uiState.savedSpot?.lng) {
        routeJob?.cancel()
        routeJob = null
        if (uiState.savedSpot != null) {
            isChoosingParkingSpot = false
        }
        routePolyline = RoutePolyline()
        routeError = null
        isFetchingRoute = false
        requestCamera(MapCameraTarget.Best)
    }

    BottomSheetScaffold(
        scaffoldState = scaffoldState,
        sheetPeekHeight = 180.dp,
        sheetShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        sheetContainerColor = MaterialTheme.colorScheme.surface,
        sheetTonalElevation = 1.dp,
        sheetShadowElevation = 4.dp,
        sheetDragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 4.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .background(
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
                        RoundedCornerShape(2.dp)
                    )
            )
        },
        sheetContent = {
            ParkingStatusPanel(
                uiState = uiState,
                isChoosingParkingSpot = isChoosingParkingSpot,
                onRequestPermission = onRequestPermission,
                onParkHere = onParkHere,
                onToggleManualSpotSelection = ::toggleManualSpotSelection,
                onClearSpot = onClearSpot,
                onStartNavigation = ::startNavigation,
                isFetchingRoute = isFetchingRoute,
                routeError = routeError,
                onSelectVehicle = onSelectVehicle,
                onAddVehicle = onAddVehicle,
                onCancelAddingVehicle = onCancelAddingVehicle,
                onUpdateVehicleDetails = onUpdateVehicleDetails,
                onRestoreHistorySpot = onRestoreHistorySpot,
                onDeleteHistoryEntry = onDeleteHistoryEntry,
                onLinkCarBluetooth = onLinkCarBluetooth,
                onSignIn = onSignIn,
                availableUpdate = availableUpdate,
                onInstallUpdate = onInstallUpdate,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            )
        },
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            mapContent(cameraRequest, isChoosingParkingSpot, ::setManualSpot, routePolyline)

            MapControls(
                hasCurrentLocation = uiState.currentLocation != null,
                hasSavedSpot = uiState.savedSpot != null,
                onFocusCurrent = { requestCamera(MapCameraTarget.CurrentLocation) },
                onToggleCarPanel = {
                    coroutineScope.launch {
                        with(scaffoldState.bottomSheetState) {
                            if (currentValue == SheetValue.Hidden) {
                                partialExpand()
                                requestCamera(MapCameraTarget.ParkedCar)
                            } else {
                                hide()
                            }
                        }
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
            )
        }
    }
}

@Composable
private fun MapControls(
    hasCurrentLocation: Boolean,
    hasSavedSpot: Boolean,
    onFocusCurrent: () -> Unit,
    onToggleCarPanel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.End
    ) {
        FloatingActionButton(
            onClick = onFocusCurrent,
            modifier = Modifier.size(48.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            Icon(Icons.Default.MyLocation, contentDescription = "Current location")
        }
        FloatingActionButton(
            onClick = onToggleCarPanel,
            modifier = Modifier.size(48.dp),
            containerColor = MaterialTheme.colorScheme.tertiary,
            contentColor = MaterialTheme.colorScheme.onTertiary
        ) {
            Icon(Icons.Default.DirectionsCar, contentDescription = "Show or hide parked car details")
        }
        if (!hasCurrentLocation && !hasSavedSpot) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(8.dp),
                tonalElevation = 2.dp
            ) {
                Text(
                    text = "Finding location",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun ParkingStatusPanel(
    uiState: ParkingUiState,
    isChoosingParkingSpot: Boolean,
    onRequestPermission: () -> Unit,
    onParkHere: () -> Unit,
    onToggleManualSpotSelection: () -> Unit,
    onClearSpot: () -> Unit,
    onStartNavigation: () -> Unit,
    isFetchingRoute: Boolean,
    routeError: String?,
    onSelectVehicle: (String) -> Unit,
    onAddVehicle: () -> Unit,
    onCancelAddingVehicle: () -> Unit,
    onUpdateVehicleDetails: (String, String, String?) -> Unit,
    onRestoreHistorySpot: (ParkingHistoryEntry) -> Unit,
    onDeleteHistoryEntry: (ParkingHistoryEntry) -> Unit,
    onLinkCarBluetooth: (String, String?) -> Unit,
    onSignIn: () -> Unit,
    availableUpdate: String?,
    onInstallUpdate: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .testTag("parking-status-panel")
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
            if (uiState.vehicles.isNotEmpty() && !uiState.isAddingVehicle) {
                VehicleSwitcher(
                    vehicles = uiState.vehicles,
                    activeVehicleId = uiState.activeVehicleId,
                    onSelect = onSelectVehicle,
                    onAddVehicle = onAddVehicle
                )
            }

            val panelState = when {
                uiState.isAddingVehicle && uiState.permissionState == PermissionState.Denied -> "denied"
                uiState.isAddingVehicle -> "adding"
                uiState.savedSpot != null -> "saved"
                uiState.permissionState == PermissionState.Denied -> "denied"
                else -> "empty"
            }
            AnimatedContent(
                targetState = panelState,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "parking-status-panel-content"
            ) { state ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (state) {
                        "saved" -> SavedSpotContent(
                            uiState = uiState,
                            isChoosingParkingSpot = isChoosingParkingSpot,
                            onRequestPermission = onRequestPermission,
                            onStartNavigation = onStartNavigation,
                            isFetchingRoute = isFetchingRoute,
                            onParkHere = onParkHere,
                            onToggleManualSpotSelection = onToggleManualSpotSelection,
                            onClearSpot = onClearSpot,
                            onUpdateVehicleDetails = onUpdateVehicleDetails,
                            onRestoreHistorySpot = onRestoreHistorySpot,
                            onDeleteHistoryEntry = onDeleteHistoryEntry,
                            onLinkCarBluetooth = onLinkCarBluetooth
                        )

                        "denied" -> PermissionContent(
                            isChoosingParkingSpot = isChoosingParkingSpot,
                            onRequestPermission = onRequestPermission,
                            onToggleManualSpotSelection = onToggleManualSpotSelection
                        )

                        "adding" -> EmptySpotContent(
                            title = "Add another car",
                            isLocating = uiState.isLocating,
                            hasCurrentLocation = uiState.currentLocation != null,
                            isChoosingParkingSpot = isChoosingParkingSpot,
                            onParkHere = onParkHere,
                            onToggleManualSpotSelection = onToggleManualSpotSelection
                        )

                        else -> EmptySpotContent(
                            isLocating = uiState.isLocating,
                            hasCurrentLocation = uiState.currentLocation != null,
                            isChoosingParkingSpot = isChoosingParkingSpot,
                            onParkHere = onParkHere,
                            onToggleManualSpotSelection = onToggleManualSpotSelection
                        )
                    }
                }
            }

            if (uiState.isAddingVehicle) {
                OutlinedButton(
                    onClick = onCancelAddingVehicle,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cancel adding car")
                }
            }

            if (isChoosingParkingSpot) {
                MessageText("Tap the map to place the parked car pin.")
            }
            if (uiState.isSyncSignedIn == false) {
                TextButton(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) {
                    Text("Sign in to sync with home server")
                }
            }
            availableUpdate?.let { version ->
                FilledTonalButton(onClick = onInstallUpdate, modifier = Modifier.fillMaxWidth()) {
                    Text("Download version $version")
                }
            }
            uiState.accuracyWarning?.let { MessageText(it) }
            uiState.errorMessage?.let { ErrorText(it) }
            routeError?.let { ErrorText(it) }
    }
}

@Composable
private fun VehicleSwitcher(
    vehicles: List<ParkingSpot>,
    activeVehicleId: String?,
    onSelect: (String) -> Unit,
    onAddVehicle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        vehicles.forEach { vehicle ->
            FilterChip(
                selected = vehicle.id == activeVehicleId,
                onClick = { onSelect(vehicle.id) },
                label = { Text(vehicle.name) }
            )
        }
        IconButton(onClick = onAddVehicle) {
            Icon(Icons.Default.Add, contentDescription = "Add another car")
        }
    }
}

@Composable
private fun PermissionContent(
    isChoosingParkingSpot: Boolean,
    onRequestPermission: () -> Unit,
    onToggleManualSpotSelection: () -> Unit
) {
    PanelHeading(
        title = "Location access needed",
        subtitle = "Save with GPS or place a pin on the map."
    )
    Button(
        onClick = onRequestPermission,
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Default.MyLocation, contentDescription = null)
        Spacer(Modifier.size(8.dp))
        Text("Allow location")
    }
    ManualSpotButton(
        isChoosingParkingSpot = isChoosingParkingSpot,
        onClick = onToggleManualSpotSelection
    )
}

@Composable
private fun EmptySpotContent(
    isLocating: Boolean,
    hasCurrentLocation: Boolean,
    isChoosingParkingSpot: Boolean,
    onParkHere: () -> Unit,
    onToggleManualSpotSelection: () -> Unit,
    title: String = "No parking spot saved"
) {
    PanelHeading(
        title = title,
        subtitle = if (hasCurrentLocation) "Ready at your current location or on the map." else "Use GPS or place a pin on the map."
    )
    Button(
        onClick = onParkHere,
        enabled = !isLocating,
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Default.DirectionsCar, contentDescription = null)
        Spacer(Modifier.size(8.dp))
        Text(if (isLocating) "Saving..." else "Park here")
    }
    ManualSpotButton(
        isChoosingParkingSpot = isChoosingParkingSpot,
        onClick = onToggleManualSpotSelection
    )
}

@Composable
private fun SavedSpotContent(
    uiState: ParkingUiState,
    isChoosingParkingSpot: Boolean,
    onRequestPermission: () -> Unit,
    onStartNavigation: () -> Unit,
    isFetchingRoute: Boolean,
    onParkHere: () -> Unit,
    onToggleManualSpotSelection: () -> Unit,
    onClearSpot: () -> Unit,
    onUpdateVehicleDetails: (String, String, String?) -> Unit,
    onRestoreHistorySpot: (ParkingHistoryEntry) -> Unit,
    onDeleteHistoryEntry: (ParkingHistoryEntry) -> Unit,
    onLinkCarBluetooth: (String, String?) -> Unit
) {
    val spot = uiState.savedSpot ?: return
    val needsLocationPermission = uiState.permissionState == PermissionState.Denied
    var isEditing by remember { mutableStateOf(false) }
    var isEditingNote by remember { mutableStateOf(false) }

    if (isEditingNote) {
        SpotNoteDialog(
            currentNote = spot.notes.orEmpty(),
            onConfirm = { note ->
                onUpdateVehicleDetails(spot.id, spot.name, note.takeIf { it.isNotBlank() })
                isEditingNote = false
            },
            onDismiss = { isEditingNote = false }
        )
    }

    if (isEditing) {
        EditVehicleDialog(
            currentName = spot.name,
            currentNotes = spot.notes.orEmpty(),
            onConfirm = { newName, newNotes ->
                onUpdateVehicleDetails(spot.id, newName, newNotes)
                isEditing = false
            },
            onDismiss = { isEditing = false }
        )
    }

    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = Icons.Default.DirectionsCar,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.tertiary
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = spot.name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = buildSavedSpotSubtitle(uiState),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = spot.notes?.takeIf { it.isNotBlank() } ?: "Add a note…",
                style = MaterialTheme.typography.bodySmall,
                color = if (spot.notes.isNullOrBlank()) MaterialTheme.colorScheme.outline
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable { isEditingNote = true }
            )
        }
        IconButton(onClick = { isEditing = true }) {
            Icon(Icons.Default.Edit, contentDescription = "Edit car name and notes")
        }
        IconButton(onClick = onClearSpot) {
            Icon(Icons.Default.Delete, contentDescription = "Clear parked spot")
        }
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Button(
            onClick = onStartNavigation,
            enabled = !isFetchingRoute && uiState.currentLocation != null,
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Default.Navigation, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(if (isFetchingRoute) "Routing..." else "Start")
        }
        FilledTonalButton(
            onClick = if (needsLocationPermission) onRequestPermission else onParkHere,
            enabled = !uiState.isLocating,
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Default.Refresh, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(if (uiState.isLocating) "Updating" else "Update")
        }
    }

    CarBluetoothButton(
        linkedAddress = uiState.bluetoothLinks.entries.find { it.value == spot.id }?.key,
        onLink = { address -> onLinkCarBluetooth(spot.id, address) }
    )

    ManualSpotButton(
        isChoosingParkingSpot = isChoosingParkingSpot,
        onClick = onToggleManualSpotSelection
    )

    if (uiState.activeVehicleHistory.isNotEmpty()) {
        HistorySection(
            entries = uiState.activeVehicleHistory,
            onRestore = onRestoreHistorySpot,
            onDelete = onDeleteHistoryEntry
        )
    }
}

@Composable
private fun HistorySection(
    entries: List<ParkingHistoryEntry>,
    onRestore: (ParkingHistoryEntry) -> Unit,
    onDelete: (ParkingHistoryEntry) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "Previous spots",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 2.dp)
        )
        entries.forEach { entry ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onRestore(entry) }
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.notes?.takeIf { it.isNotBlank() } ?: "car",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(entry.savedAtMillis)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    Icons.Default.Place,
                    contentDescription = "Restore this spot",
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                IconButton(
                    onClick = { onDelete(entry) },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Delete history entry",
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SpotNoteDialog(
    currentNote: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var note by remember(currentNote) { mutableStateOf(currentNote) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Spot note") },
        text = {
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Level, row, landmark…") },
                minLines = 2
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(note) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun EditVehicleDialog(
    currentName: String,
    currentNotes: String,
    onConfirm: (name: String, notes: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(currentName) }
    var notes by remember { mutableStateOf(currentNotes) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit car") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (level, row, etc.)") }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name, notes) }, enabled = name.isNotBlank()) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ManualSpotButton(
    isChoosingParkingSpot: Boolean,
    onClick: () -> Unit
) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Default.Place, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.size(6.dp))
        Text(if (isChoosingParkingSpot) "Cancel pin" else "Set pin on map")
    }
}

@Composable
private fun PanelHeading(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MessageText(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun ErrorText(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error
    )
}

private fun buildSavedSpotSubtitle(uiState: ParkingUiState): String {
    val spot = uiState.savedSpot ?: return ""
    val savedTime = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(spot.savedAtMillis))
    val distance = formatDistance(uiState.distanceMeters)

    val poorAccuracy = spot.accuracyMeters?.takeIf { it > 50f }?.let { "±${it.roundToInt()} m" }
    return listOfNotNull(distance, poorAccuracy, "Saved $savedTime").joinToString(" | ")
}
