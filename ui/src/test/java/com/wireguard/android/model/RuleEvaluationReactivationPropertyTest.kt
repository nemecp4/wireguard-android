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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Feature: on-demand-mode, Property 5: Re-activation on Non-Matching Network
 *
 * **Validates: Requirements 2.4, 3.6**
 *
 * For any tunnel in on-demand triggered state, when the current network does not match any
 * disconnect rule (not CELLULAR when disconnectOnMobile triggered it, or WiFi SSID not in
 * normalized trustedWifiSsids list), evaluating on-demand rules SHALL produce a "re-activate"
 * action for that tunnel.
 *
 * Re-activation condition: !evaluateDisconnectRule(settings, networkType, currentSsid) == true
 */
@OptIn(ExperimentalKotest::class)
class RuleEvaluationReactivationPropertyTest {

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
     * Represents a tunnel that was triggered by a mobile network rule.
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
     * Represents a tunnel that was triggered by a trusted WiFi rule.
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
     * Generator for OnDemandSettings with both rules enabled.
     */
    private val arbSettingsBothRulesEnabled: Arb<OnDemandSettings> = arbitrary {
        val trustedList = arbTrustedSsidList.bind()
        OnDemandSettings(
            enabled = true,
            disconnectOnMobile = true,
            disconnectOnTrustedWifi = true,
            trustedWifiSsids = trustedList
        )
    }

    /**
     * Generator for non-cellular network types (WIFI, OTHER, UNKNOWN).
     * These are networks where disconnectOnMobile should NOT trigger.
     */
    private val arbNonCellularNetworkType: Arb<NetworkType> = Arb.element(
        NetworkType.WIFI,
        NetworkType.OTHER,
        NetworkType.UNKNOWN
    )

    @Test
    fun `disconnectOnMobile enabled but network is not cellular should re-activate`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSettingsDisconnectOnMobile, arbNonCellularNetworkType, arbSsid) { settings, networkType, ssid ->
                // If disconnectOnTrustedWifi is also enabled and we happen to be on a matching WiFi,
                // then re-activation should NOT happen. Only test non-matching scenarios.
                val currentSsid = if (networkType == NetworkType.WIFI) ssid else null
                val normalizedList = settings.trustedWifiSsids.map { it.trim() }.filter { it.isNotEmpty() }
                val wouldMatchTrustedWifi = settings.disconnectOnTrustedWifi &&
                    networkType == NetworkType.WIFI &&
                    currentSsid != null &&
                    normalizedList.contains(currentSsid)

                if (!wouldMatchTrustedWifi) {
                    val shouldDisconnect = NetworkMonitor.evaluateDisconnectRule(
                        settings = settings,
                        networkType = networkType,
                        currentSsid = currentSsid
                    )
                    assertFalse(
                        "disconnectOnMobile=true but network=$networkType (not CELLULAR) should allow re-activation",
                        shouldDisconnect
                    )
                }
            }
        }
    }

    @Test
    fun `disconnectOnTrustedWifi enabled but SSID not in trusted list should re-activate`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSettingsDisconnectOnTrustedWifi, arbSsid) { settings, randomSsid ->
                // Ensure the random SSID is NOT in the trusted list (after normalization)
                val normalizedList = settings.trustedWifiSsids.map { it.trim() }.filter { it.isNotEmpty() }
                if (randomSsid !in normalizedList) {
                    // Skip if disconnectOnMobile would still trigger (cellular check not applicable here since we're on WiFi)
                    val shouldDisconnect = NetworkMonitor.evaluateDisconnectRule(
                        settings = settings,
                        networkType = NetworkType.WIFI,
                        currentSsid = randomSsid
                    )

                    // If disconnectOnMobile is true and networkType is CELLULAR it would match, but
                    // we're testing WiFi with non-matching SSID here, so it should not disconnect
                    assertFalse(
                        "disconnectOnTrustedWifi=true but SSID '$randomSsid' not in trusted list should allow re-activation",
                        shouldDisconnect
                    )
                }
            }
        }
    }

    @Test
    fun `both rules enabled but network is OTHER or UNKNOWN should re-activate`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSettingsBothRulesEnabled, arbSsid) { settings, ssid ->
                for (networkType in listOf(NetworkType.OTHER, NetworkType.UNKNOWN)) {
                    val shouldDisconnect = NetworkMonitor.evaluateDisconnectRule(
                        settings = settings,
                        networkType = networkType,
                        currentSsid = ssid
                    )
                    assertFalse(
                        "Both rules enabled but network=$networkType should allow re-activation",
                        shouldDisconnect
                    )
                }
            }
        }
    }

    @Test
    fun `both rules enabled on non-trusted WiFi should re-activate`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSettingsBothRulesEnabled, arbSsid) { settings, randomSsid ->
                // Ensure the random SSID is NOT in the trusted list
                val normalizedList = settings.trustedWifiSsids.map { it.trim() }.filter { it.isNotEmpty() }
                if (randomSsid !in normalizedList) {
                    val shouldDisconnect = NetworkMonitor.evaluateDisconnectRule(
                        settings = settings,
                        networkType = NetworkType.WIFI,
                        currentSsid = randomSsid
                    )
                    assertFalse(
                        "Both rules enabled but WiFi SSID '$randomSsid' not in trusted list should allow re-activation",
                        shouldDisconnect
                    )
                }
            }
        }
    }

    @Test
    fun `triggered tunnel on cellular when only disconnectOnTrustedWifi is enabled should re-activate`() {
        runBlocking {
            val arbSettingsOnlyTrustedWifi: Arb<OnDemandSettings> = arbitrary {
                OnDemandSettings(
                    enabled = true,
                    disconnectOnMobile = false,
                    disconnectOnTrustedWifi = true,
                    trustedWifiSsids = arbTrustedSsidList.bind()
                )
            }
            checkAll(PropTestConfig(iterations = 100), arbSettingsOnlyTrustedWifi) { settings ->
                val shouldDisconnect = NetworkMonitor.evaluateDisconnectRule(
                    settings = settings,
                    networkType = NetworkType.CELLULAR,
                    currentSsid = null
                )
                assertFalse(
                    "disconnectOnMobile=false on CELLULAR should allow re-activation",
                    shouldDisconnect
                )
            }
        }
    }

    @Test
    fun `null SSID on WiFi with disconnectOnTrustedWifi enabled should re-activate`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSettingsDisconnectOnTrustedWifi) { settings ->
                // When SSID cannot be determined (null), trusted WiFi rule should not match
                val shouldDisconnect = NetworkMonitor.evaluateDisconnectRule(
                    settings = settings,
                    networkType = NetworkType.WIFI,
                    currentSsid = null
                )
                // disconnectOnMobile could still trigger if on cellular, but here we're on WiFi
                // and SSID is null, so trusted WiFi rule won't match.
                // Only check if disconnectOnMobile would not trigger (we're on WIFI not CELLULAR)
                assertFalse(
                    "WiFi with null SSID + disconnectOnTrustedWifi should allow re-activation (can't match without SSID)",
                    shouldDisconnect
                )
            }
        }
    }
}
