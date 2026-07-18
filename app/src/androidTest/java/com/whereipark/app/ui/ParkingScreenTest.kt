package com.whereipark.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.whereipark.app.data.ParkingSpot
import com.whereipark.app.location.LocationSnapshot
import org.junit.Rule
import org.junit.Test

class ParkingScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun emptyStateShowsParkButton() {
        composeRule.setContent {
            WhereIParkTheme {
                ParkingScreen(
                    uiState = ParkingUiState(permissionState = PermissionState.Granted),
                    onRequestPermission = {},
                    onParkHere = {},
                    onSetManualSpot = { _, _ -> },
                    onClearSpot = {},
                    onSelectVehicle = {},
                    onAddVehicle = {},
                    onCancelAddingVehicle = {},
                    onUpdateVehicleDetails = { _, _, _ -> },
                    onRestoreHistorySpot = { },
                    onDeleteHistoryEntry = { },
                    mapContent = { _, _, _, _ -> Box(Modifier.fillMaxSize().testTag("map")) }
                )
            }
        }

        composeRule.onNodeWithTag("map").assertIsDisplayed()
        composeRule.onNodeWithText("Park here").assertIsDisplayed()
        composeRule.onNodeWithText("Set pin on map").assertIsDisplayed()
    }

    @Test
    fun permissionDeniedShowsAllowLocationButton() {
        composeRule.setContent {
            WhereIParkTheme {
                ParkingScreen(
                    uiState = ParkingUiState(permissionState = PermissionState.Denied),
                    onRequestPermission = {},
                    onParkHere = {},
                    onSetManualSpot = { _, _ -> },
                    onClearSpot = {},
                    onSelectVehicle = {},
                    onAddVehicle = {},
                    onCancelAddingVehicle = {},
                    onUpdateVehicleDetails = { _, _, _ -> },
                    onRestoreHistorySpot = { },
                    onDeleteHistoryEntry = { },
                    mapContent = { _, _, _, _ -> Box(Modifier.fillMaxSize().testTag("map")) }
                )
            }
        }

        composeRule.onNodeWithText("Location access needed").assertIsDisplayed()
        composeRule.onNodeWithText("Allow location").assertIsDisplayed()
        composeRule.onNodeWithText("Set pin on map").assertIsDisplayed()
    }

    @Test
    fun savedStateShowsPrimaryActions() {
        val spot = ParkingSpot(
            id = "vehicle-1",
            name = "Car 1",
            lat = 37.4219983,
            lng = -122.084,
            accuracyMeters = 8f,
            savedAtMillis = 1_234L
        )
        composeRule.setContent {
            WhereIParkTheme {
                ParkingScreen(
                    uiState = ParkingUiState(
                        permissionState = PermissionState.Granted,
                        currentLocation = LocationSnapshot(
                            lat = 37.4219983,
                            lng = -122.084,
                            accuracyMeters = 8f,
                            timestampMillis = 100L
                        ),
                        vehicles = listOf(spot),
                        activeVehicleId = spot.id,
                        distanceMeters = 0.0
                    ),
                    onRequestPermission = {},
                    onParkHere = {},
                    onSetManualSpot = { _, _ -> },
                    onClearSpot = {},
                    onSelectVehicle = {},
                    onAddVehicle = {},
                    onCancelAddingVehicle = {},
                    onUpdateVehicleDetails = { _, _, _ -> },
                    onRestoreHistorySpot = { },
                    onDeleteHistoryEntry = { },
                    mapContent = { _, _, _, _ -> Box(Modifier.fillMaxSize().testTag("map")) }
                )
            }
        }

        composeRule.onNodeWithText("Car 1").assertIsDisplayed()
        composeRule.onNodeWithText("Start").assertIsDisplayed()
        composeRule.onNodeWithText("Update").assertIsDisplayed()
        composeRule.onNodeWithText("Set pin on map").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Clear parked spot").assertIsDisplayed()
    }

    @Test
    fun multipleVehiclesShowSwitcherChips() {
        val car1 = ParkingSpot(
            id = "vehicle-1",
            name = "Car 1",
            lat = 37.4219983,
            lng = -122.084,
            accuracyMeters = null,
            savedAtMillis = 1_000L
        )
        val car2 = ParkingSpot(
            id = "vehicle-2",
            name = "Car 2",
            lat = 40.7128,
            lng = -74.0060,
            accuracyMeters = null,
            savedAtMillis = 2_000L
        )
        composeRule.setContent {
            WhereIParkTheme {
                ParkingScreen(
                    uiState = ParkingUiState(
                        permissionState = PermissionState.Granted,
                        vehicles = listOf(car1, car2),
                        activeVehicleId = car2.id
                    ),
                    onRequestPermission = {},
                    onParkHere = {},
                    onSetManualSpot = { _, _ -> },
                    onClearSpot = {},
                    onSelectVehicle = {},
                    onAddVehicle = {},
                    onCancelAddingVehicle = {},
                    onUpdateVehicleDetails = { _, _, _ -> },
                    onRestoreHistorySpot = { },
                    onDeleteHistoryEntry = { },
                    mapContent = { _, _, _, _ -> Box(Modifier.fillMaxSize().testTag("map")) }
                )
            }
        }

        composeRule.onNodeWithText("Car 1").assertIsDisplayed()
        composeRule.onNodeWithText("Car 2").assertIsDisplayed()
    }

    @Test
    fun setPinModeShowsMapInstruction() {
        composeRule.setContent {
            WhereIParkTheme {
                ParkingScreen(
                    uiState = ParkingUiState(permissionState = PermissionState.Granted),
                    onRequestPermission = {},
                    onParkHere = {},
                    onSetManualSpot = { _, _ -> },
                    onClearSpot = {},
                    onSelectVehicle = {},
                    onAddVehicle = {},
                    onCancelAddingVehicle = {},
                    onUpdateVehicleDetails = { _, _, _ -> },
                    onRestoreHistorySpot = { },
                    onDeleteHistoryEntry = { },
                    mapContent = { _, _, _, _ -> Box(Modifier.fillMaxSize().testTag("map")) }
                )
            }
        }

        composeRule.onNodeWithText("Set pin on map").performClick()

        composeRule.onNodeWithText("Cancel pin").assertIsDisplayed()
        composeRule.onNodeWithText("Tap the map to place the parked car pin.").assertIsDisplayed()
    }
}
