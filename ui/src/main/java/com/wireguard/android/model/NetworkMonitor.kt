/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.model

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import com.wireguard.android.backend.Tunnel
import com.wireguard.android.ondemand.SsidMatcher
import com.wireguard.android.util.applicationScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class NetworkType {
    CELLULAR,
    WIFI,
    OTHER,
    UNKNOWN
}

class NetworkMonitor(
    private val context: Context,
    private val tunnelManager: TunnelManager
) {
    private val connectivityManager: ConnectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager: WifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    private var isMonitoring = false
    private var debounceJob: Job? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            onConnectivityChanged()
        }

        override fun onLost(network: Network) {
            onConnectivityChanged()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            onConnectivityChanged()
        }
    }

    fun start() {
        // Check if any tunnel has on-demand enabled and register if so
        applicationScope.launch {
            registerIfNeededAsync()
        }
    }

    fun stop() {
        unregisterCallback()
        debounceJob?.cancel()
        debounceJob = null
    }

    fun onTunnelOnDemandChanged(tunnel: ObservableTunnel) {
        applicationScope.launch {
            registerIfNeededAsync()
            // Evaluate rules immediately so we don't wait for the next network callback
            evaluateRules()
        }
    }

    /**
     * Called when a tunnel is activated (state changes to UP).
     * Triggers immediate rule evaluation so trusted WiFi detection
     * doesn't have to wait for the next ConnectivityManager callback.
     */
    fun onTunnelStateChanged(tunnel: ObservableTunnel) {
        if (tunnel.onDemandSettings.enabled && tunnel.state == Tunnel.State.UP) {
            // Small delay to let the network settle after VPN comes up
            debounceJob?.cancel()
            debounceJob = applicationScope.launch {
                delay(3000L) // 3 seconds for VPN + WiFi state to settle
                evaluateRules()
            }
        }
    }

    private suspend fun registerIfNeededAsync() {
        val anyOnDemandEnabled = hasAnyOnDemandEnabledAsync()
        if (anyOnDemandEnabled && !isMonitoring) {
            registerCallback()
        } else if (!anyOnDemandEnabled && isMonitoring) {
            unregisterCallback()
        }
    }

    private suspend fun hasAnyOnDemandEnabledAsync(): Boolean {
        val tunnels = tunnelManager.getTunnels()
        return tunnels.any { it.onDemandSettings.enabled }
    }

    private fun registerCallback() {
        if (isMonitoring) return
        try {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(request, networkCallback)
            isMonitoring = true
            Log.i(TAG, "Registered network callback")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register network callback", e)
        }
    }

    private fun unregisterCallback() {
        if (!isMonitoring) return
        try {
            connectivityManager.unregisterNetworkCallback(networkCallback)
            isMonitoring = false
            Log.i(TAG, "Unregistered network callback")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to unregister network callback", e)
        }
    }

    private fun onConnectivityChanged() {
        debounceJob?.cancel()
        debounceJob = applicationScope.launch {
            delay(DEBOUNCE_DELAY_MS)
            evaluateRules()
        }
    }

    private fun evaluateRules() {
        val networkType = getCurrentNetworkType()
        Log.d(TAG, "evaluateRules called, current network type: $networkType")

        // If we cannot determine the network type, take no action (Requirement 6.4)
        if (networkType == NetworkType.UNKNOWN) {
            Log.d(TAG, "Unknown network type, skipping rule evaluation")
            return
        }

        val currentSsid = if (networkType == NetworkType.WIFI) getCurrentWifiSsid() else null
        Log.d(TAG, "Current WiFi SSID: '${currentSsid ?: "<null>"}'")

        applicationScope.launch {
            val tunnels = tunnelManager.getTunnels()
            for (tunnel in tunnels) {
                val settings = tunnel.onDemandSettings
                if (!settings.enabled) continue

                try {
                    evaluateTunnel(tunnel, settings, networkType, currentSsid)
                } catch (e: Exception) {
                    // On backend error, log failure and leave tunnel in current state (Requirement 2.5)
                    Log.e(TAG, "Error evaluating on-demand rules for tunnel ${tunnel.name}", e)
                }
            }
        }
    }

    private suspend fun evaluateTunnel(
        tunnel: ObservableTunnel,
        settings: com.wireguard.android.ondemand.OnDemandSettings,
        networkType: NetworkType,
        currentSsid: String?
    ) {
        val isActive = tunnel.state == Tunnel.State.UP
        val isTriggered = tunnel.onDemandTriggered

        Log.d(TAG, "evaluateTunnel ${tunnel.name}: active=$isActive, triggered=$isTriggered, " +
            "disconnectOnTrustedWifi=${settings.disconnectOnTrustedWifi}, " +
            "trustedSsids=${settings.trustedWifiSsids}, currentSsid='$currentSsid'")

        // Check disconnect rules only for active (UP) tunnels
        if (isActive && !isTriggered) {
            // Check disconnect-on-mobile rule (Requirement 2.3)
            if (settings.disconnectOnMobile && networkType == NetworkType.CELLULAR) {
                Log.i(TAG, "Disconnecting tunnel ${tunnel.name}: mobile network detected")
                try {
                    tunnelManager.setTunnelState(tunnel, Tunnel.State.DOWN)
                    tunnel.onOnDemandTriggeredChanged(true)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to disconnect tunnel ${tunnel.name} on mobile", e)
                }
                return
            }

            // Check trusted WiFi rule (Requirement 3.5)
            if (settings.disconnectOnTrustedWifi && networkType == NetworkType.WIFI && currentSsid != null) {
                if (SsidMatcher.matches(currentSsid, settings.trustedWifiSsids)) {
                    Log.i(TAG, "Disconnecting tunnel ${tunnel.name}: trusted WiFi '$currentSsid' detected")
                    try {
                        tunnelManager.setTunnelState(tunnel, Tunnel.State.DOWN)
                        tunnel.onOnDemandTriggeredChanged(true)
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to disconnect tunnel ${tunnel.name} on trusted WiFi", e)
                    }
                    return
                }
            }
        }

        // Check re-activation condition for triggered tunnels (Requirements 2.4, 3.6)
        if (isTriggered && tunnel.state == Tunnel.State.DOWN) {
            val shouldReactivate = !shouldDisconnect(settings, networkType, currentSsid)
            if (shouldReactivate) {
                Log.i(TAG, "Re-activating tunnel ${tunnel.name}: triggering condition no longer matches")
                try {
                    tunnelManager.setTunnelState(tunnel, Tunnel.State.UP)
                    tunnel.onOnDemandTriggeredChanged(false)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to re-activate tunnel ${tunnel.name}", e)
                }
            }
        }
    }

    /**
     * Determines if the current network conditions match any disconnect rule for the given settings.
     */
    private fun shouldDisconnect(
        settings: com.wireguard.android.ondemand.OnDemandSettings,
        networkType: NetworkType,
        currentSsid: String?
    ): Boolean = evaluateDisconnectRule(settings, networkType, currentSsid)

    companion object {
        private const val TAG = "WireGuard/NetworkMonitor"
        private const val DEBOUNCE_DELAY_MS = 2000L

        /**
         * Pure function that evaluates whether a disconnect rule matches the current network state.
         * Extracted for testability.
         *
         * Returns true if:
         * - disconnectOnMobile is enabled AND networkType is CELLULAR, OR
         * - disconnectOnTrustedWifi is enabled AND networkType is WIFI AND currentSsid matches trustedWifiSsids
         */
        internal fun evaluateDisconnectRule(
            settings: com.wireguard.android.ondemand.OnDemandSettings,
            networkType: NetworkType,
            currentSsid: String?
        ): Boolean {
            if (settings.disconnectOnMobile && networkType == NetworkType.CELLULAR) {
                return true
            }
            if (settings.disconnectOnTrustedWifi && networkType == NetworkType.WIFI && currentSsid != null) {
                if (SsidMatcher.matches(currentSsid, settings.trustedWifiSsids)) {
                    return true
                }
            }
            return false
        }
    }

    private fun getCurrentNetworkType(): NetworkType {
        // When a VPN is active, activeNetwork is the VPN. We need to check the underlying
        // transport by iterating all networks and finding the non-VPN one with internet.
        val activeNetwork = connectivityManager.activeNetwork
            ?: return NetworkType.UNKNOWN
        val activeCaps = connectivityManager.getNetworkCapabilities(activeNetwork)
            ?: return NetworkType.UNKNOWN

        // If the active network is NOT a VPN, use it directly
        if (!activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
            return networkTypeFromCapabilities(activeCaps)
        }

        // Active network is the VPN — find the underlying transport
        for (network in connectivityManager.allNetworks) {
            val caps = connectivityManager.getNetworkCapabilities(network) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
            return networkTypeFromCapabilities(caps)
        }

        return NetworkType.UNKNOWN
    }

    private fun networkTypeFromCapabilities(capabilities: NetworkCapabilities): NetworkType {
        return when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkType.CELLULAR
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkType.WIFI
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkType.OTHER
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> NetworkType.OTHER
            else -> NetworkType.UNKNOWN
        }
    }

    @Suppress("deprecation")
    fun getCurrentWifiSsid(): String? {
        // When a VPN is active, activeNetwork points to the VPN rather than the underlying WiFi.
        // We need to find the actual WiFi network by iterating all networks.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // On Android 10+, find the WiFi network from all registered networks
            for (network in connectivityManager.allNetworks) {
                val caps = connectivityManager.getNetworkCapabilities(network) ?: continue
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue
                // Skip VPN networks that also report WiFi transport
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                val wifiInfo = caps.transportInfo as? android.net.wifi.WifiInfo ?: continue
                val ssid = wifiInfo.ssid?.removeSurrounding("\"")
                    ?.takeIf { it != "<unknown ssid>" && it.isNotEmpty() }
                if (ssid != null) {
                    Log.d(TAG, "Got WiFi SSID via NetworkCapabilities: '$ssid'")
                    return ssid
                }
            }
            // Fallback: try WifiManager in case NetworkCapabilities didn't work
            try {
                val wifiInfo = wifiManager.connectionInfo
                val ssid = wifiInfo?.ssid?.removeSurrounding("\"")
                    ?.takeIf { it != "<unknown ssid>" && it.isNotEmpty() }
                if (ssid != null) {
                    Log.d(TAG, "Got WiFi SSID via WifiManager fallback: '$ssid'")
                }
                return ssid
            } catch (e: SecurityException) {
                Log.w(TAG, "Cannot access WifiManager (missing ACCESS_WIFI_STATE?)", e)
                return null
            }
        } else {
            // On older versions, WifiManager works reliably
            try {
                val wifiInfo = wifiManager.connectionInfo
                val ssid = wifiInfo?.ssid?.removeSurrounding("\"")
                    ?.takeIf { it != "<unknown ssid>" && it.isNotEmpty() }
                Log.d(TAG, "Got WiFi SSID via WifiManager (legacy): '$ssid'")
                return ssid
            } catch (e: SecurityException) {
                Log.w(TAG, "Cannot access WifiManager (missing ACCESS_WIFI_STATE?)", e)
                return null
            }
        }
    }
}
