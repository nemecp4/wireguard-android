/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.util

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.core.location.LocationManagerCompat

/**
 * Helper for managing WiFi-related permissions required to read the current SSID.
 * Android 8-12 requires ACCESS_FINE_LOCATION; Android 13+ additionally requires NEARBY_WIFI_DEVICES.
 */
object WifiPermissionHelper {

    /**
     * Returns the set of runtime permissions required for WiFi SSID detection on the current
     * Android version.
     *
     * - Android 8.0–12: ACCESS_FINE_LOCATION
     * - Android 13+: ACCESS_FINE_LOCATION and NEARBY_WIFI_DEVICES
     */
    fun getRequiredPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.NEARBY_WIFI_DEVICES
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    /**
     * Checks whether all required WiFi permissions are granted.
     */
    fun hasRequiredPermissions(context: Context): Boolean {
        return getRequiredPermissions().all { permission ->
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * Checks whether device location services are enabled. WiFi SSID detection requires
     * location services to be active even when the permission is granted.
     */
    fun isLocationEnabled(context: Context): Boolean {
        val locationManager = context.getSystemService<LocationManager>() ?: return false
        return LocationManagerCompat.isLocationEnabled(locationManager)
    }

    /**
     * Checks whether the system recommends showing a permission rationale for any of the
     * required WiFi permissions. Returns true if at least one permission should show a rationale.
     */
    fun shouldShowRationale(activity: Activity): Boolean {
        return getRequiredPermissions().any { permission ->
            ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
        }
    }
}
