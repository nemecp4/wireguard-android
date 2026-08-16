/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.ondemand

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build

/**
 * Encapsulates version-aware logic for retrieving known WiFi networks from the device.
 *
 * - Pre-API 29: Uses [WifiManager.getConfiguredNetworks] to list all saved networks.
 * - API 29+: Falls back to the currently connected SSID only, since getConfiguredNetworks()
 *   returns an empty list for non-system apps on Android 10 and above.
 *
 * All results are deduplicated preserving first-occurrence order, and surrounding quotes
 * are stripped from SSID strings. [SecurityException] is caught and results in empty list/null.
 */
class WifiNetworkProvider(private val context: Context) {

    /**
     * Returns the list of known/saved WiFi SSIDs available on the device.
     *
     * - Pre-API 29: Uses [WifiManager.getConfiguredNetworks], extracts SSIDs,
     *   strips surrounding double-quotes, and deduplicates.
     * - API 29+: Returns the currently connected SSID (if available) as a single-element list.
     *
     * Returns an empty list if permissions are missing or retrieval fails.
     */
    @Suppress("DEPRECATION")
    fun getKnownNetworks(): List<String> {
        return try {
            val wifiManager = context.applicationContext
                .getSystemService(Context.WIFI_SERVICE) as? WifiManager
                ?: return emptyList()

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                val configuredNetworks = wifiManager.configuredNetworks ?: return emptyList()
                configuredNetworks
                    .mapNotNull { config -> config.SSID?.stripQuotes() }
                    .filter { it.isNotEmpty() }
                    .distinctBy { it }
            } else {
                val currentSsid = getCurrentSsid()
                if (currentSsid != null) listOf(currentSsid) else emptyList()
            }
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    /**
     * Returns the SSID of the currently connected WiFi network, or null if not connected
     * to WiFi or the SSID cannot be determined.
     *
     * Strips surrounding quotes and returns null for `<unknown ssid>` or null/empty values.
     */
    @Suppress("DEPRECATION")
    fun getCurrentSsid(): String? {
        return try {
            val wifiManager = context.applicationContext
                .getSystemService(Context.WIFI_SERVICE) as? WifiManager
                ?: return null

            val connectionInfo = wifiManager.connectionInfo ?: return null
            val ssid = connectionInfo.ssid?.stripQuotes()

            when {
                ssid.isNullOrEmpty() -> null
                ssid == UNKNOWN_SSID -> null
                else -> ssid
            }
        } catch (_: SecurityException) {
            null
        }
    }

    private companion object {
        private const val UNKNOWN_SSID = "<unknown ssid>"
    }
}

/**
 * Strips surrounding double-quotes from an SSID string.
 * Android's WifiManager returns SSIDs wrapped in quotes (e.g., `"MyNetwork"`).
 */
private fun String.stripQuotes(): String {
    return if (length >= 2 && startsWith('"') && endsWith('"')) {
        substring(1, length - 1)
    } else {
        this
    }
}
