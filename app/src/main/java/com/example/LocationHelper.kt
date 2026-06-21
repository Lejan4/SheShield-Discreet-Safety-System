package com.example

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.util.Log

object LocationHelper {
    private const val TAG = "DeviceMonitorService"

    // Default if GPS scan fails completely
    const val DEFAULT_LAT = 43.8563
    const val DEFAULT_LON = 18.4131

    @SuppressLint("MissingPermission")
    fun getOfflineLocation(context: Context): LocationResult? {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (locationManager == null) {
            Log.e(TAG, "LocationManager is null")
            return null
        }

        var location: Location? = null

        // Try to check last known locations first
        try {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                location = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            }
            if (location == null && locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                location = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            }
            if (location == null) {
                location = locationManager.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Location permissions missing or error: ${e.message}")
        } catch (e: Exception) {
            Log.e(TAG, "Error getting last known location: ${e.message}")
        }

        if (location != null) {
            Log.i(TAG, "Using last known location: ${location.latitude}, ${location.longitude}")
            return LocationResult(location.latitude, location.longitude, "Last Known Location")
        }

        Log.i(TAG, "No cached location available.")
        return null
    }

    data class LocationResult(val latitude: Double, val longitude: Double, val provider: String)
}
