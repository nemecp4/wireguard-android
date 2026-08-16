/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.ondemand

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

object OnDemandSettingsSerializer {

    private const val KEY_ENABLED = "enabled"
    private const val KEY_DISCONNECT_ON_MOBILE = "disconnectOnMobile"
    private const val KEY_DISCONNECT_ON_TRUSTED_WIFI = "disconnectOnTrustedWifi"
    private const val KEY_TRUSTED_WIFI_SSIDS = "trustedWifiSsids"

    fun serialize(settings: OnDemandSettings): String {
        val json = JSONObject()
        json.put(KEY_ENABLED, settings.enabled)
        json.put(KEY_DISCONNECT_ON_MOBILE, settings.disconnectOnMobile)
        json.put(KEY_DISCONNECT_ON_TRUSTED_WIFI, settings.disconnectOnTrustedWifi)
        val ssidsArray = JSONArray()
        for (ssid in settings.trustedWifiSsids) {
            ssidsArray.put(ssid)
        }
        json.put(KEY_TRUSTED_WIFI_SSIDS, ssidsArray)
        return json.toString()
    }

    fun deserialize(json: String): OnDemandSettings {
        return try {
            val obj = JSONObject(json)

            val enabled = obj.get(KEY_ENABLED)
            val disconnectOnMobile = obj.get(KEY_DISCONNECT_ON_MOBILE)
            val disconnectOnTrustedWifi = obj.get(KEY_DISCONNECT_ON_TRUSTED_WIFI)
            val trustedWifiSsids = obj.get(KEY_TRUSTED_WIFI_SSIDS)

            // Validate types
            if (enabled !is Boolean ||
                disconnectOnMobile !is Boolean ||
                disconnectOnTrustedWifi !is Boolean ||
                trustedWifiSsids !is JSONArray
            ) {
                return OnDemandSettings.DEFAULT
            }

            // Parse SSID array - all entries must be strings
            val ssidList = mutableListOf<String>()
            for (i in 0 until trustedWifiSsids.length()) {
                val entry = trustedWifiSsids.get(i)
                if (entry !is String) {
                    return OnDemandSettings.DEFAULT
                }
                ssidList.add(entry)
            }

            OnDemandSettings(
                enabled = enabled,
                disconnectOnMobile = disconnectOnMobile,
                disconnectOnTrustedWifi = disconnectOnTrustedWifi,
                trustedWifiSsids = ssidList
            )
        } catch (_: JSONException) {
            OnDemandSettings.DEFAULT
        }
    }
}
