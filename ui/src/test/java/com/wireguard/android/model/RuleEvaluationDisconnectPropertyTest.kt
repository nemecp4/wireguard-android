/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.model

import com.wireguard.android.ondemand.OnDemandSettings
import io.kotest.common.ExperimentalKotest
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Feature: on-demand-mode, Property 4: Network Rule Evaluation Triggers Disconnection
 *
 * Validates: Requirements 2.3, 3.5, 6.3
 *
 * For any active tunnel with on-demand mode enabled, when the current network matches a
 * disconnect rule (CELLULAR with disconnectOnMobile enabled, or WiFi SSID in normalized
 * trustedWifiSsids list with disconnectOnTrustedWifi enabled), evaluating on-demand rules
 * SHALL produce a "disconnect" action for that tunnel.
 */
@OptIn(ExperimentalKotest::class)
class RuleEvaluationDisconnectPropertyTest {

    /**
     * Generator for non-empty printable SSID strings (1..32 chars).
     */
    private val arbSsid: Arb<String> = arbitrary {
        val length = Arb.int(1..32).bind()
        buildString {
            repeat(length) {
                append(Arb.int(33..126).bind().toChar())
            }
        }
    }

    /**
     * Generator for a list of trusted SSIDs (1..10 entries).
     */
    private val arbTrustedSsidList: Arb<List<String>> = Arb.list(arbSsid, 1..10)

    /**
     * Generator for OnDemandSettings with disconnectOnMobile enabled.
     */
    private val arbSettingsDisconnectOnMobile: Arb<OnDemandSettings> = arbitrary {
        OnDemandSettings(
            enabled = true,
            disconnectOnMobile = true,
            disconnectOnTrustedWifi = Arb.boolean().bind(),
            trustedWifiSsids = Arb.list(arbSsid, 0..5).bind()
        )
    }

    /**
     * Generator for OnDemandSettings with disconnectOnTrustedWifi enabled and a non-empty trusted list.
     */
    private val arbSettingsDisconnectOnTrustedWifi: Arb<OnDemandSettings> = arbitrary {
        val trustedList = arbTrustedSsidList.bind()
        OnDemandSettings(
            enabled = true,
            disconnectOnMobile = Arb.boolean().bind(),
            disconnectOnTrustedWifi = true,
            trustedWifiSsids = trustedList
        )
    }

    /**
     * Generator for arbitrary OnDemandSettings (may or may not trigger disconnect).
     */
    private val arbSettings: Arb<OnDemandSettings> = arbitrary {
        OnDemandSettings(
            enabled = true,
            disconnectOnMobile = Arb.boolean().bind(),
            disconnectOnTrustedWifi = Arb.boolean().bind(),
            trustedWifiSsids = Arb.list(arbSsid, 0..10).bind()
        )
    }

    /**
     * Generator for NetworkType values.
     */
    private val arbNetworkType: Arb<NetworkType> = Arb.element(
        NetworkType.CELLULAR,
        NetworkType.WIFI,
        NetworkType.OTHER,
        NetworkType.UNKNOWN
    )

    @Test
    fun `cellular network with disconnectOnMobile triggers disconnection`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSettingsDisconnectOnMobile) { settings ->
                val result = NetworkMonitor.evaluateDisconnectRule(
                    settings = settings,
                    networkType = NetworkType.CELLULAR,
                    currentSsid = null
                )
                assertTrue(
                    "Cellular + disconnectOnMobile=true should trigger disconnect",
                    result
                )
            }
        }
    }

    @Test
    fun `wifi with matching SSID and disconnectOnTrustedWifi triggers disconnection`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSettingsDisconnectOnTrustedWifi) { settings ->
                // Pick an SSID from the trusted list to simulate a match
                val matchingSsid = settings.trustedWifiSsids.firstOrNull { it.trim().isNotEmpty() }
                if (matchingSsid != null) {
                    val result = NetworkMonitor.evaluateDisconnectRule(
                        settings = settings,
                        networkType = NetworkType.WIFI,
                        currentSsid = matchingSsid.trim()
                    )
                    assertTrue(
                        "WiFi SSID '$matchingSsid' in trusted list + disconnectOnTrustedWifi=true should trigger disconnect",
                        result
                    )
                }
            }
        }
    }

    /**
     * Generator for OnDemandSettings with disconnectOnMobile explicitly disabled.
     */
    private val arbSettingsNoDisconnectOnMobile: Arb<OnDemandSettings> = arbitrary {
        OnDemandSettings(
            enabled = true,
            disconnectOnMobile = false,
            disconnectOnTrustedWifi = Arb.boolean().bind(),
            trustedWifiSsids = Arb.list(arbSsid, 0..5).bind()
        )
    }

    @Test
    fun `cellular without disconnectOnMobile does NOT trigger disconnection`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSettingsNoDisconnectOnMobile) { settings ->
                val result = NetworkMonitor.evaluateDisconnectRule(
                    settings = settings,
                    networkType = NetworkType.CELLULAR,
                    currentSsid = null
                )
                assertEquals(
                    "Cellular + disconnectOnMobile=false should NOT trigger disconnect",
                    false,
                    result
                )
            }
        }
    }

    @Test
    fun `wifi with non-matching SSID does NOT trigger disconnection`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSettingsDisconnectOnTrustedWifi, arbSsid) { settings, randomSsid ->
                // Ensure the random SSID is NOT in the trusted list (after normalization)
                val normalizedList = settings.trustedWifiSsids.map { it.trim() }.filter { it.isNotEmpty() }
                if (randomSsid !in normalizedList) {
                    val result = NetworkMonitor.evaluateDisconnectRule(
                        settings = settings,
                        networkType = NetworkType.WIFI,
                        currentSsid = randomSsid
                    )
                    assertEquals(
                        "WiFi SSID '$randomSsid' NOT in trusted list should NOT trigger disconnect",
                        false,
                        result
                    )
                }
            }
        }
    }

    @Test
    fun `non-cellular non-wifi networks never trigger disconnection regardless of settings`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSettings, arbSsid) { settings, ssid ->
                for (networkType in listOf(NetworkType.OTHER, NetworkType.UNKNOWN)) {
                    val result = NetworkMonitor.evaluateDisconnectRule(
                        settings = settings,
                        networkType = networkType,
                        currentSsid = ssid
                    )
                    assertEquals(
                        "Network type $networkType should never trigger disconnect regardless of settings",
                        false,
                        result
                    )
                }
            }
        }
    }
}
