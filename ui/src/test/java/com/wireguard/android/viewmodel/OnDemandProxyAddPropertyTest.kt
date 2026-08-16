/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.viewmodel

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
 * Feature: wifi-list-ux, Property 2: Add Correctness
 *
 * Validates: Requirements 2.2, 2.4, 2.5, 2.7, 3.2, 5.1
 *
 * For any current trusted SSID list with fewer than 20 entries, and any non-empty (after trimming)
 * SSID string that is not already in the list (case-sensitive), adding the SSID SHALL produce a list
 * that equals the original list with the trimmed SSID appended at the end. For any whitespace-only
 * input, list at maximum capacity, or case-sensitive duplicate, the list SHALL remain unchanged.
 */
@OptIn(ExperimentalKotest::class)
class OnDemandProxyAddPropertyTest {

    /**
     * Generator for non-empty printable SSID strings (1..32 chars).
     * Uses printable ASCII characters (33..126) excluding comma (44) since comma is
     * the serialization delimiter in trustedWifiSsids.
     */
    private val arbSsid: Arb<String> = arbitrary {
        val length = Arb.int(1..32).bind()
        buildString {
            repeat(length) {
                // Printable ASCII range excluding comma (44) which is the list separator
                val charPool = (33..43) + (45..126)
                val idx = Arb.int(0 until charPool.size).bind()
                append(charPool[idx].toChar())
            }
        }
    }

    /**
     * Generator for a list of unique SSIDs (0..20 entries, each ≤32 chars).
     */
    private val arbSsidList: Arb<List<String>> = arbitrary {
        val size = Arb.int(0..20).bind()
        val ssids = mutableSetOf<String>()
        while (ssids.size < size) {
            ssids.add(arbSsid.bind())
        }
        ssids.toList()
    }

    /**
     * Generator for whitespace-only strings (spaces and tabs, 0..10 chars).
     */
    private val arbWhitespaceOnly: Arb<String> = arbitrary {
        val length = Arb.int(0..10).bind()
        buildString {
            repeat(length) {
                append(Arb.element(' ', '\t').bind())
            }
        }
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
    fun `valid new SSID is appended to the list`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSsidList, arbSsid) { existingList, newSsid ->
                // Only test when list is under limit and SSID is not a duplicate
                if (existingList.size < 20 && !existingList.contains(newSsid)) {
                    val proxy = proxyWithList(existingList)

                    val result = proxy.addTrustedSsid(newSsid)

                    assertEquals(
                        "Adding a valid, non-duplicate SSID to a non-full list should return ADDED",
                        AddSsidResult.ADDED,
                        result
                    )
                    val resultList = proxy.getTrustedSsidList()
                    assertEquals(
                        "Result list should equal original list with new SSID appended",
                        existingList + newSsid,
                        resultList
                    )
                }
            }
        }
    }

    @Test
    fun `whitespace-only input leaves list unchanged`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSsidList, arbWhitespaceOnly) { existingList, whitespaceInput ->
                val proxy = proxyWithList(existingList)
                val listBefore = proxy.getTrustedSsidList()

                val result = proxy.addTrustedSsid(whitespaceInput)

                assertEquals(
                    "Adding whitespace-only input should return EMPTY",
                    AddSsidResult.EMPTY,
                    result
                )
                assertEquals(
                    "List should remain unchanged after adding whitespace-only input",
                    listBefore,
                    proxy.getTrustedSsidList()
                )
            }
        }
    }

    /**
     * Generator for a list of unique SSIDs with 1..19 entries (under the limit).
     * This ensures we can test duplicate detection without hitting the AT_LIMIT check first.
     */
    private val arbSsidListUnderLimit: Arb<List<String>> = arbitrary {
        val size = Arb.int(1..19).bind()
        val ssids = mutableSetOf<String>()
        while (ssids.size < size) {
            ssids.add(arbSsid.bind())
        }
        ssids.toList()
    }

    @Test
    fun `duplicate SSID leaves list unchanged`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSsidListUnderLimit) { existingList ->
                // Pick a random existing entry to attempt to re-add
                val proxy = proxyWithList(existingList)
                val duplicateSsid = existingList.random()
                val listBefore = proxy.getTrustedSsidList()

                val result = proxy.addTrustedSsid(duplicateSsid)

                assertEquals(
                    "Adding a duplicate SSID should return DUPLICATE",
                    AddSsidResult.DUPLICATE,
                    result
                )
                assertEquals(
                    "List should remain unchanged after adding duplicate",
                    listBefore,
                    proxy.getTrustedSsidList()
                )
            }
        }
    }

    @Test
    fun `adding to a full list (20 entries) leaves list unchanged`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSsid) { newSsid ->
                // Generate a full list of 20 unique SSIDs that doesn't contain newSsid
                val fullList = mutableListOf<String>()
                var counter = 0
                while (fullList.size < 20) {
                    val candidate = "SSID_${counter}_${counter.hashCode()}"
                    if (candidate != newSsid && candidate.length <= 32) {
                        fullList.add(candidate)
                    }
                    counter++
                }

                val proxy = proxyWithList(fullList)
                val listBefore = proxy.getTrustedSsidList()

                val result = proxy.addTrustedSsid(newSsid)

                assertEquals(
                    "Adding to a full list should return AT_LIMIT",
                    AddSsidResult.AT_LIMIT,
                    result
                )
                assertEquals(
                    "List should remain unchanged when at capacity",
                    listBefore,
                    proxy.getTrustedSsidList()
                )
            }
        }
    }

    @Test
    fun `input with leading and trailing whitespace is trimmed before adding`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSsidList, arbSsid) { existingList, newSsid ->
                if (existingList.size < 20 && !existingList.contains(newSsid)) {
                    val proxy = proxyWithList(existingList)
                    val paddedInput = "  \t $newSsid  \t "

                    val result = proxy.addTrustedSsid(paddedInput)

                    assertEquals(
                        "Adding a padded valid SSID should return ADDED",
                        AddSsidResult.ADDED,
                        result
                    )
                    val resultList = proxy.getTrustedSsidList()
                    assertTrue(
                        "The trimmed SSID should be in the result list",
                        resultList.contains(newSsid)
                    )
                    assertEquals(
                        "Result list should equal original with trimmed SSID appended",
                        existingList + newSsid,
                        resultList
                    )
                }
            }
        }
    }
}
