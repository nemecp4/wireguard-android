/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.ondemand

data class OnDemandSettings(
    val enabled: Boolean = false,
    val disconnectOnMobile: Boolean = false,
    val disconnectOnTrustedWifi: Boolean = false,
    val trustedWifiSsids: List<String> = emptyList()
) {
    companion object {
        val DEFAULT = OnDemandSettings()
        const val MAX_SSID_COUNT = 50
        const val MAX_SSID_LENGTH = 32
    }
}
