/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.viewmodel

import io.kotest.common.ExperimentalKotest
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Feature: wifi-list-ux, Property 3: Remove Correctness
 *
 * Validates: Requirements 3.3, 5.2
 *
 * For any trusted SSID list containing a given SSID, removing that SSID SHALL produce a list
 * that is identical to the original except the removed entry is absent, with all other entries
 * preserving their relative order.
 */
@OptIn(ExperimentalKotest::class)
class OnDemandProxyRemovePropertyTest {

    /**
     * Generator for non-empty printable SSID strings (1..32 chars).
     * Uses printable ASCII characters (33..126) excluding comma (44) since the
     * underlying data model uses comma-separated strings for storage.
     */
    private val arbSsid: Arb<String> = arbitrary {
        val length = Arb.int(1..32).bind()
        buildString {
            repeat(length) {
                var ch: Int
                do {
                    ch = Arb.int(33..126).bind()
                } while (ch == 44) // exclude comma
                append(ch.toChar())
            }
        }
    }

    /**
     * Generator for a list of unique SSIDs (1..20 entries, each ≤32 chars).
     */
    private val arbNonEmptySsidList: Arb<List<String>> = arbitrary {
        val size = Arb.int(1..20).bind()
        val ssids = mutableSetOf<String>()
        while (ssids.size < size) {
            ssids.add(arbSsid.bind())
        }
        ssids.toList()
    }

    /**
     * Helper to create an OnDemandProxy with a pre-populated trusted list.
     */
    private fun proxyWithList(ssids: List<String>): OnDemandProxy {
        val proxy = OnDemandProxy()
        proxy.trustedWifiSsids = ssids.joinToString(", ")
        return proxy
    }

    @Test
    fun `removing an existing entry produces list without that entry and preserves order`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbNonEmptySsidList) { existingList ->
                // Pick a random entry to remove
                val indexToRemove = (0 until existingList.size).random()
                val ssidToRemove = existingList[indexToRemove]

                val proxy = proxyWithList(existingList)

                val result = proxy.removeTrustedSsid(ssidToRemove)

                assertTrue(
                    "Removing an existing SSID should return true",
                    result
                )

                val resultList = proxy.getTrustedSsidList()

                assertFalse(
                    "Removed SSID '$ssidToRemove' should be absent from the result list",
                    resultList.contains(ssidToRemove)
                )

                // All other entries should preserve relative order
                val expectedList = existingList.filter { it != ssidToRemove }
                assertEquals(
                    "All other entries should preserve their relative order",
                    expectedList,
                    resultList
                )
            }
        }
    }

    @Test
    fun `removing an entry not in the list returns false and leaves list unchanged`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbNonEmptySsidList, arbSsid) { existingList, ssidToRemove ->
                // Only test when the SSID is not in the list
                if (!existingList.contains(ssidToRemove)) {
                    val proxy = proxyWithList(existingList)
                    val listBefore = proxy.getTrustedSsidList()

                    val result = proxy.removeTrustedSsid(ssidToRemove)

                    assertFalse(
                        "Removing a non-existent SSID should return false",
                        result
                    )
                    assertEquals(
                        "List should remain unchanged when removing a non-existent entry",
                        listBefore,
                        proxy.getTrustedSsidList()
                    )
                }
            }
        }
    }
}
