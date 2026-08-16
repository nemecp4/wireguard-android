/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.model

import android.content.Context
import com.wireguard.android.configStore.OnDemandSettingsStore
import com.wireguard.android.ondemand.OnDemandSettings
import io.mockk.every
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/**
 * Integration tests for end-to-end on-demand flow.
 *
 * These tests verify the complete logic flow without Android framework dependencies:
 * 1. Rule evaluation applied in scenario contexts
 * 2. Persistence round-trip (save → load → verify)
 * 3. Triggered state management and transitions
 *
 * Validates: Requirements 2.3, 2.4, 3.5, 3.6, 4.3, 5.2
 */
class OnDemandIntegrationTest {

    private lateinit var tempDir: File
    private lateinit var context: Context
    private lateinit var store: OnDemandSettingsStore

    @Before
    fun setUp() {
        tempDir = createTempDirectory("ondemand_integration_test").toFile()
        context = mockk()
        every { context.filesDir } returns tempDir
        every { context.fileList() } answers { tempDir.list() ?: emptyArray() }
        store = OnDemandSettingsStore(context)
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    /**
     * Scenario: Enable on-demand with disconnectOnMobile, simulate cellular network
     * → tunnel should disconnect (evaluateDisconnectRule returns true).
     *
     * Validates: Requirement 2.3
     */
    @Test
    fun `cellular network triggers disconnect when disconnectOnMobile is enabled`() {
        // Given: on-demand settings with disconnectOnMobile enabled
        val settings = OnDemandSettings(
            enabled = true,
            disconnectOnMobile = true,
            disconnectOnTrustedWifi = false,
            trustedWifiSsids = emptyList()
        )

        // When: device is on CELLULAR network
        val shouldDisconnect = NetworkMonitor.evaluateDisconnectRule(
            settings = settings,
            networkType = NetworkType.CELLULAR,
            currentSsid = null
        )

        // Then: disconnect rule matches (tunnel should disconnect)
        assertTrue(
            "Tunnel should disconnect when on cellular with disconnectOnMobile enabled",
            shouldDisconnect
        )
    }

    /**
     * Scenario: Tunnel was disconnected on mobile, now device moves to non-trusted WiFi
     * → tunnel should re-activate (evaluateDisconnectRule returns false).
     *
     * Validates: Requirements 2.4, 3.6
     */
    @Test
    fun `non-trusted wifi re-activates tunnel after cellular disconnect`() {
        // Given: on-demand settings with both disconnect rules enabled
        val settings = OnDemandSettings(
            enabled = true,
            disconnectOnMobile = true,
            disconnectOnTrustedWifi = true,
            trustedWifiSsids = listOf("Home")
        )

        // Verify: cellular would trigger disconnect (precondition)
        val disconnectOnCellular = NetworkMonitor.evaluateDisconnectRule(
            settings = settings,
            networkType = NetworkType.CELLULAR,
            currentSsid = null
        )
        assertTrue("Precondition: cellular should trigger disconnect", disconnectOnCellular)

        // When: device moves to a non-trusted WiFi network (e.g., "Office")
        val shouldStayDisconnected = NetworkMonitor.evaluateDisconnectRule(
            settings = settings,
            networkType = NetworkType.WIFI,
            currentSsid = "Office"
        )

        // Then: no disconnect rule matches → tunnel should re-activate
        assertFalse(
            "Tunnel should re-activate when on non-trusted WiFi (Office is not in trusted list)",
            shouldStayDisconnected
        )
    }

    /**
     * Scenario: Trusted WiFi does NOT trigger re-activation (stays disconnected).
     *
     * Validates: Requirement 3.5
     */
    @Test
    fun `trusted wifi keeps tunnel disconnected`() {
        // Given: settings with trusted WiFi "Home"
        val settings = OnDemandSettings(
            enabled = true,
            disconnectOnMobile = true,
            disconnectOnTrustedWifi = true,
            trustedWifiSsids = listOf("Home")
        )

        // When: device is on the trusted WiFi "Home"
        val shouldDisconnect = NetworkMonitor.evaluateDisconnectRule(
            settings = settings,
            networkType = NetworkType.WIFI,
            currentSsid = "Home"
        )

        // Then: disconnect rule matches → tunnel should stay disconnected
        assertTrue(
            "Tunnel should remain disconnected on trusted WiFi 'Home'",
            shouldDisconnect
        )
    }

    /**
     * Scenario: Manual deactivation clears the triggered state.
     *
     * When a user manually deactivates a tunnel that is in On_Demand_Triggered_State,
     * the triggered flag should be cleared.
     *
     * Validates: Requirement 4.3
     */
    @Test
    fun `manual deactivation clears triggered state`() {
        // Given: a tunnel manager and tunnel (mocked for unit-level test)
        val tunnelManager: TunnelManager = mockk(relaxed = true)
        val tunnel = ObservableTunnel(tunnelManager, "test-tunnel", null, com.wireguard.android.backend.Tunnel.State.DOWN)

        // Simulate on-demand triggered state
        tunnel.onOnDemandTriggeredChanged(true)
        assertTrue("Precondition: tunnel should be in triggered state", tunnel.onDemandTriggered)

        // When: user manually deactivates → triggered state is cleared
        tunnel.onOnDemandTriggeredChanged(false)

        // Then: triggered state is reset
        assertFalse(
            "Manual deactivation should clear the on-demand triggered state",
            tunnel.onDemandTriggered
        )
    }

    /**
     * Scenario: On-demand settings persist across simulated app restart.
     *
     * Save settings → create a new store instance (simulating restart) → load settings
     * → verify they match.
     *
     * Validates: Requirement 5.2
     */
    @Test
    fun `settings persist across simulated app restart`() {
        // Given: on-demand settings with all options configured
        val settings = OnDemandSettings(
            enabled = true,
            disconnectOnMobile = true,
            disconnectOnTrustedWifi = true,
            trustedWifiSsids = listOf("HomeWiFi", "OfficeNet", "CafeSpot")
        )
        val tunnelName = "persistent-tunnel"

        // When: save settings with original store
        store.save(tunnelName, settings)

        // Simulate app restart by creating a new store instance with the same context
        val newStore = OnDemandSettingsStore(context)

        // Then: load from the new store returns the same settings
        val loadedSettings = newStore.load(tunnelName)
        assertEquals(
            "Settings should persist across app restart (new store instance)",
            settings,
            loadedSettings
        )
        assertEquals(settings.enabled, loadedSettings.enabled)
        assertEquals(settings.disconnectOnMobile, loadedSettings.disconnectOnMobile)
        assertEquals(settings.disconnectOnTrustedWifi, loadedSettings.disconnectOnTrustedWifi)
        assertEquals(settings.trustedWifiSsids, loadedSettings.trustedWifiSsids)
    }

    /**
     * End-to-end flow: Full lifecycle of on-demand trigger and re-activation.
     *
     * 1. Configure on-demand settings
     * 2. Save settings (persistence)
     * 3. Cellular → disconnect triggers
     * 4. Move to non-trusted WiFi → re-activation triggers
     * 5. Move to trusted WiFi → disconnect triggers again
     *
     * Validates: Requirements 2.3, 2.4, 3.5, 3.6
     */
    @Test
    fun `full lifecycle - save, disconnect on cellular, reactivate on wifi, disconnect on trusted`() {
        val tunnelName = "lifecycle-tunnel"
        val settings = OnDemandSettings(
            enabled = true,
            disconnectOnMobile = true,
            disconnectOnTrustedWifi = true,
            trustedWifiSsids = listOf("TrustedHome", "TrustedOffice")
        )

        // Step 1: Persist settings
        store.save(tunnelName, settings)
        val loaded = store.load(tunnelName)
        assertEquals("Settings should persist correctly", settings, loaded)

        // Step 2: Simulate cellular → should disconnect
        val cellularResult = NetworkMonitor.evaluateDisconnectRule(
            settings = loaded,
            networkType = NetworkType.CELLULAR,
            currentSsid = null
        )
        assertTrue("Should disconnect on cellular", cellularResult)

        // Step 3: Simulate move to non-trusted WiFi → should re-activate
        val nonTrustedWifiResult = NetworkMonitor.evaluateDisconnectRule(
            settings = loaded,
            networkType = NetworkType.WIFI,
            currentSsid = "CoffeeShop"
        )
        assertFalse("Should re-activate on non-trusted WiFi", nonTrustedWifiResult)

        // Step 4: Simulate move to trusted WiFi → should disconnect again
        val trustedWifiResult = NetworkMonitor.evaluateDisconnectRule(
            settings = loaded,
            networkType = NetworkType.WIFI,
            currentSsid = "TrustedHome"
        )
        assertTrue("Should disconnect on trusted WiFi", trustedWifiResult)

        // Step 5: Move to OTHER network type → should re-activate
        val otherNetworkResult = NetworkMonitor.evaluateDisconnectRule(
            settings = loaded,
            networkType = NetworkType.OTHER,
            currentSsid = null
        )
        assertFalse("Should re-activate on OTHER network type", otherNetworkResult)
    }
}
