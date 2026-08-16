/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.ondemand

import io.kotest.common.ExperimentalKotest
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Feature: on-demand-mode, Property 6: SSID Matching Is Case-Sensitive With Normalization
 *
 * Validates: Requirements 3.7, 3.8
 *
 * For any trusted WiFi list and any SSID string, the match function SHALL:
 * (a) trim leading/trailing whitespace from each list entry,
 * (b) discard entries empty after trimming, and
 * (c) return true if and only if the SSID is byte-for-byte equal to one of the remaining entries.
 */
@OptIn(ExperimentalKotest::class)
class SsidMatcherPropertyTest {

    /**
     * Generator for non-empty printable SSID strings (1..32 chars).
     * Uses printable ASCII characters excluding pure whitespace to produce meaningful SSIDs.
     */
    private val arbSsid: Arb<String> = arbitrary {
        val length = Arb.int(1..32).bind()
        buildString {
            repeat(length) {
                // Printable ASCII range: '!' (33) through '~' (126) - no leading/trailing space issues
                append(Arb.int(33..126).bind().toChar())
            }
        }
    }

    /**
     * Generator for whitespace padding (spaces and tabs).
     */
    private val arbWhitespace: Arb<String> = arbitrary {
        val length = Arb.int(0..5).bind()
        buildString {
            repeat(length) {
                append(Arb.element(' ', '\t').bind())
            }
        }
    }

    /**
     * Generator for a trusted list entry: an SSID optionally padded with whitespace.
     */
    private val arbPaddedSsid: Arb<String> = arbitrary {
        val ssid = arbSsid.bind()
        val leading = arbWhitespace.bind()
        val trailing = arbWhitespace.bind()
        "$leading$ssid$trailing"
    }

    /**
     * Generator for whitespace-only or empty entries (should be discarded).
     */
    private val arbEmptyEntry: Arb<String> = arbitrary {
        val length = Arb.int(0..5).bind()
        buildString {
            repeat(length) {
                append(Arb.element(' ', '\t').bind())
            }
        }
    }

    @Test
    fun `SSID present in trusted list after trimming should match`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSsid, Arb.list(arbPaddedSsid, 0..10), arbWhitespace, arbWhitespace) { ssid, otherEntries, leading, trailing ->
                // Insert the target SSID (possibly with whitespace padding) into the trusted list
                val paddedTarget = "$leading$ssid$trailing"
                val trustedList = otherEntries + paddedTarget

                assertEquals(
                    "SSID '$ssid' should match in trusted list containing padded entry '$paddedTarget'",
                    true,
                    SsidMatcher.matches(ssid, trustedList)
                )
            }
        }
    }

    @Test
    fun `SSID with different casing should NOT match - case sensitive`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSsid) { ssid ->
                // Only test if changing case actually produces a different string
                val altered = ssid.uppercase()
                if (altered != ssid) {
                    // Trusted list contains only the altered-case version
                    val trustedList = listOf(altered)
                    assertEquals(
                        "SSID '$ssid' should NOT match uppercase version '$altered' (case-sensitive)",
                        false,
                        SsidMatcher.matches(ssid, trustedList)
                    )
                }

                val alteredLower = ssid.lowercase()
                if (alteredLower != ssid) {
                    val trustedList = listOf(alteredLower)
                    assertEquals(
                        "SSID '$ssid' should NOT match lowercase version '$alteredLower' (case-sensitive)",
                        false,
                        SsidMatcher.matches(ssid, trustedList)
                    )
                }
            }
        }
    }

    @Test
    fun `entries with surrounding whitespace should still match after trimming`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSsid, arbWhitespace, arbWhitespace) { ssid, leading, trailing ->
                val paddedEntry = "$leading$ssid$trailing"
                val trustedList = listOf(paddedEntry)

                assertEquals(
                    "SSID '$ssid' should match padded entry '$paddedEntry' after trimming",
                    true,
                    SsidMatcher.matches(ssid, trustedList)
                )
            }
        }
    }

    @Test
    fun `empty or whitespace-only entries should be discarded and not affect matching`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSsid, Arb.list(arbEmptyEntry, 1..5)) { ssid, emptyEntries ->
                // A list containing only empty/whitespace entries should never match anything
                assertEquals(
                    "SSID '$ssid' should NOT match a list of only empty/whitespace entries",
                    false,
                    SsidMatcher.matches(ssid, emptyEntries)
                )

                // Adding empty entries to a list that contains the SSID should still match
                val trustedList = emptyEntries + ssid
                assertEquals(
                    "SSID '$ssid' should match when it's in the list even with empty entries present",
                    true,
                    SsidMatcher.matches(ssid, trustedList)
                )
            }
        }
    }

    @Test
    fun `padding an SSID with whitespace in the list should still match the trimmed version`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSsid, Arb.list(arbPaddedSsid, 0..5)) { ssid, otherEntries ->
                // Create various whitespace-padded versions of the same SSID
                val paddings = listOf(
                    " $ssid",
                    "$ssid ",
                    "  $ssid  ",
                    "\t$ssid\t",
                    " \t $ssid \t "
                )

                for (padded in paddings) {
                    val trustedList = otherEntries + padded
                    assertEquals(
                        "SSID '$ssid' should match padded entry '$padded' after trimming",
                        true,
                        SsidMatcher.matches(ssid, trustedList)
                    )
                }
            }
        }
    }
}
