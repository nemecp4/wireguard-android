/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Integration tests for the full add/remove/save cycle of trusted WiFi SSIDs.
 *
 * These tests exercise the complete flow:
 * addTrustedSsid / removeTrustedSsid → resolve() → OnDemandSettings →
 * OnDemandProxy.from(settings) → getTrustedSsidList()
 *
 * Validates: Requirements 2.2, 2.5, 2.7, 3.3, 5.1, 5.2, 5.4, 5.5
 */
class OnDemandProxySsidIntegrationTest {

    /**
     * Full add → resolve → serialize → deserialize → verify same list.
     *
     * Validates: Requirements 5.1, 5.4, 5.5
     */
    @Test
    fun `add SSIDs then resolve and reload produces same list`() {
        val proxy = OnDemandProxy()

        assertEquals(AddSsidResult.ADDED, proxy.addTrustedSsid("HomeWifi"))
        assertEquals(AddSsidResult.ADDED, proxy.addTrustedSsid("Office"))

        // Resolve to OnDemandSettings
        val settings = proxy.resolve()

        // Reload from settings into a new proxy
        val reloaded = OnDemandProxy.from(settings)

        assertEquals(listOf("HomeWifi", "Office"), reloaded.getTrustedSsidList())
    }

    /**
     * Add then remove SSID → verify list state correct, then resolve and reload.
     *
     * Validates: Requirements 3.3, 5.2, 5.4, 5.5
     */
    @Test
    fun `add then remove produces correct list after resolve and reload`() {
        val proxy = OnDemandProxy()

        assertEquals(AddSsidResult.ADDED, proxy.addTrustedSsid("Net1"))
        assertEquals(AddSsidResult.ADDED, proxy.addTrustedSsid("Net2"))
        assertEquals(AddSsidResult.ADDED, proxy.addTrustedSsid("Net3"))

        assertTrue(proxy.removeTrustedSsid("Net2"))

        // Verify immediate state
        assertEquals(listOf("Net1", "Net3"), proxy.getTrustedSsidList())

        // Resolve and reload
        val settings = proxy.resolve()
        val reloaded = OnDemandProxy.from(settings)

        assertEquals(listOf("Net1", "Net3"), reloaded.getTrustedSsidList())
    }

    /**
     * Add 20 SSIDs then attempt 21st → verify AT_LIMIT and list size is 20.
     *
     * Validates: Requirements 2.7
     */
    @Test
    fun `adding 21st SSID returns AT_LIMIT and list remains at 20`() {
        val proxy = OnDemandProxy()

        // Add 20 unique SSIDs
        for (i in 1..20) {
            val ssid = "SSID_%02d".format(i)
            assertEquals("Adding $ssid should succeed", AddSsidResult.ADDED, proxy.addTrustedSsid(ssid))
        }

        // Attempt to add 21st
        assertEquals(AddSsidResult.AT_LIMIT, proxy.addTrustedSsid("SSID_21"))

        // Verify list size is still 20
        assertEquals(20, proxy.getTrustedSsidList().size)
    }

    /**
     * Add duplicate → verify DUPLICATE result and list unchanged.
     *
     * Validates: Requirements 2.2, 2.5
     */
    @Test
    fun `adding duplicate SSID returns DUPLICATE and list is unchanged`() {
        val proxy = OnDemandProxy()

        assertEquals(AddSsidResult.ADDED, proxy.addTrustedSsid("MyNetwork"))
        assertEquals(AddSsidResult.DUPLICATE, proxy.addTrustedSsid("MyNetwork"))

        // Verify list has exactly one "MyNetwork"
        val list = proxy.getTrustedSsidList()
        assertEquals(1, list.size)
        assertEquals("MyNetwork", list[0])
    }

    /**
     * Empty input → verify EMPTY result and list unchanged.
     *
     * Validates: Requirements 2.2
     */
    @Test
    fun `adding empty or whitespace SSID returns EMPTY and list is unchanged`() {
        val proxy = OnDemandProxy()

        assertEquals(AddSsidResult.EMPTY, proxy.addTrustedSsid(""))
        assertEquals(AddSsidResult.EMPTY, proxy.addTrustedSsid("   "))

        assertEquals(emptyList<String>(), proxy.getTrustedSsidList())
    }
}
