package com.whereipark.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.whereipark.app.data.ParkingStore
import com.whereipark.app.location.LocationProvider

class ParkingViewModelFactory(
    private val parkingStore: ParkingStore,
    private val locationProvider: LocationProvider
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(ParkingViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return ParkingViewModel(
            parkingStore = parkingStore,
            locationProvider = locationProvider
        ) as T
    }
}
