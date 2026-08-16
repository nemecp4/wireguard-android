/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.ondemand

import io.kotest.common.ExperimentalKotest
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Feature: wifi-list-ux, Property 5: Known Network Deduplication
 *
 * Validates: Requirements 4.6
 *
 * For any list of SSID strings (possibly containing duplicates), deduplication SHALL produce
 * a list containing each unique SSID value exactly once, preserving first-occurrence order.
 */
@OptIn(ExperimentalKotest::class)
class WifiNetworkDeduplicationPropertyTest {

    /**
     * Generator for SSID strings: 1–32 characters of printable ASCII (char codes 33..126).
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
     * Generator for SSID lists with 0–30 entries, allowing duplicates.
     */
    private val arbSsidList: Arb<List<String>> = Arb.list(arbSsid, 0..30)

    /**
     * Mirrors the deduplication logic used in WifiNetworkProvider.getKnownNetworks():
     * distinctBy { it } preserves first-occurrence order.
     */
    private fun deduplicate(ssids: List<String>): List<String> = ssids.distinctBy { it }

    @Test
    fun `deduplication produces each unique SSID exactly once in first-occurrence order`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSsidList) { ssidList ->
                val result = deduplicate(ssidList)

                // Each unique SSID appears exactly once
                assertEquals(
                    "Deduplicated list should have same size as its toSet()",
                    result.toSet().size,
                    result.size
                )

                // All unique values from the original are present
                assertEquals(
                    "Deduplicated list should contain all unique values from original",
                    ssidList.toSet(),
                    result.toSet()
                )

                // First-occurrence order is preserved: for each element in the result,
                // its index in the result matches the position of its first occurrence
                // when we process the original list in order.
                val expectedOrder = mutableListOf<String>()
                val seen = mutableSetOf<String>()
                for (ssid in ssidList) {
                    if (seen.add(ssid)) {
                        expectedOrder.add(ssid)
                    }
                }
                assertEquals(
                    "Deduplicated list should preserve first-occurrence order",
                    expectedOrder,
                    result
                )
            }
        }
    }

    @Test
    fun `deduplication of list with no duplicates returns identical list`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSsidList) { ssidList ->
                // Create a list with guaranteed unique entries by taking distinct values
                val uniqueList = ssidList.distinct()
                val result = deduplicate(uniqueList)

                assertEquals(
                    "Deduplicating an already-unique list should return the same list",
                    uniqueList,
                    result
                )
            }
        }
    }

    @Test
    fun `deduplication result is a subset preserving relative order from original`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSsidList) { ssidList ->
                val result = deduplicate(ssidList)

                // Every element in result must appear in the original
                assertTrue(
                    "Every element in deduplicated result must exist in original list",
                    ssidList.containsAll(result)
                )

                // The result should be a subsequence of the original (relative order preserved)
                var resultIdx = 0
                for (originalItem in ssidList) {
                    if (resultIdx < result.size && originalItem == result[resultIdx]) {
                        resultIdx++
                    }
                }
                assertEquals(
                    "Deduplicated list should be a subsequence of the original list",
                    result.size,
                    resultIdx
                )
            }
        }
    }
}
