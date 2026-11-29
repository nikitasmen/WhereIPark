package com.whereipark.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.whereipark.app.data.ParkingStore
import com.whereipark.app.data.ParkingSync
import com.whereipark.app.location.LocationProvider

class ParkingViewModelFactory(
    private val parkingStore: ParkingStore,
    private val locationProvider: LocationProvider,
    private val sync: ParkingSync?
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(ParkingViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return ParkingViewModel(
            parkingStore = parkingStore,
            locationProvider = locationProvider,
            sync = sync
        ) as T
    }
}
