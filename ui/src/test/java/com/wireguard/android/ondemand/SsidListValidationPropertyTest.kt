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
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Feature: on-demand-mode, Property 7: SSID List Validation
 *
 * Validates: Requirements 3.3
 *
 * For any comma-separated input string, parsing it into an SSID list SHALL accept input
 * that produces at most 20 entries each at most 32 characters after trimming, and SHALL
 * reject input that exceeds these limits.
 */
@OptIn(ExperimentalKotest::class)
class SsidListValidationPropertyTest {

    /**
     * Generator for a valid SSID entry (1..32 printable ASCII chars, excluding comma
     * since comma is the delimiter in the input format).
     */
    private val arbValidSsid: Arb<String> = arbitrary {
        val length = Arb.int(1..32).bind()
        buildString {
            repeat(length) {
                // Printable ASCII excluding comma (44): '!' (33) through '~' (126)
                var c = Arb.int(33..125).bind()
                if (c >= 44) c++ // skip comma
                append(c.toChar())
            }
        }
    }

    /**
     * Generator for an SSID entry that exceeds 32 characters (33..64 chars, excluding comma).
     */
    private val arbTooLongSsid: Arb<String> = arbitrary {
        val length = Arb.int(33..64).bind()
        buildString {
            repeat(length) {
                var c = Arb.int(33..125).bind()
                if (c >= 44) c++ // skip comma
                append(c.toChar())
            }
        }
    }

    /**
     * Generator for optional whitespace padding around entries.
     */
    private val arbPadding: Arb<String> = arbitrary {
        val length = Arb.int(0..3).bind()
        buildString {
            repeat(length) { append(' ') }
        }
    }

    @Test
    fun `valid input with at most 20 entries each at most 32 chars is accepted`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), Arb.list(arbValidSsid, 1..20)) { entries ->
                val commaSeparated = entries.joinToString(",")
                val result = SsidMatcher.parseAndValidate(commaSeparated)

                assertTrue(
                    "Input with ${entries.size} valid entries (each ≤32 chars) should be accepted, but got failure: ${result.exceptionOrNull()?.message}",
                    result.isSuccess
                )
            }
        }
    }

    @Test
    fun `valid input with whitespace padding is accepted after trimming`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), Arb.list(arbValidSsid, 1..20), arbPadding, arbPadding) { entries, leadPad, trailPad ->
                val commaSeparated = entries.joinToString(",") { "$leadPad$it$trailPad" }
                val result = SsidMatcher.parseAndValidate(commaSeparated)

                assertTrue(
                    "Padded input with ${entries.size} valid entries should be accepted after trimming",
                    result.isSuccess
                )
            }
        }
    }

    @Test
    fun `input with more than 20 non-empty entries is rejected`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), Arb.list(arbValidSsid, 21..40)) { entries ->
                val commaSeparated = entries.joinToString(",")
                val result = SsidMatcher.parseAndValidate(commaSeparated)

                assertTrue(
                    "Input with ${entries.size} entries (>20) should be rejected, but was accepted",
                    result.isFailure
                )
                assertTrue(
                    "Failure should be IllegalArgumentException",
                    result.exceptionOrNull() is IllegalArgumentException
                )
            }
        }
    }

    @Test
    fun `input with any entry exceeding 32 characters after trimming is rejected`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), Arb.list(arbValidSsid, 0..5), arbTooLongSsid) { validEntries, tooLong ->
                // Insert one too-long entry among valid entries
                val allEntries = validEntries + tooLong
                val commaSeparated = allEntries.joinToString(",")
                val result = SsidMatcher.parseAndValidate(commaSeparated)

                assertTrue(
                    "Input containing entry of ${tooLong.length} chars (>32) should be rejected, but was accepted",
                    result.isFailure
                )
                assertTrue(
                    "Failure should be IllegalArgumentException",
                    result.exceptionOrNull() is IllegalArgumentException
                )
            }
        }
    }

    @Test
    fun `empty and whitespace-only entries are discarded before count validation`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), Arb.list(arbValidSsid, 1..20), Arb.int(1..10)) { validEntries, emptyCount ->
                // Add empty/whitespace-only entries that should be discarded
                val emptyEntries = List(emptyCount) { "   " }
                val allEntries = validEntries + emptyEntries
                val commaSeparated = allEntries.joinToString(",")
                val result = SsidMatcher.parseAndValidate(commaSeparated)

                assertTrue(
                    "Whitespace-only entries should be discarded; ${validEntries.size} valid entries should be accepted",
                    result.isSuccess
                )
            }
        }
    }

    @Test
    fun `empty input produces success with empty list`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbPadding) { padding ->
                // Generate inputs that are empty or only whitespace/commas
                val inputs = listOf("", ",", ",,", "$padding,$padding", "$padding")
                for (input in inputs) {
                    val result = SsidMatcher.parseAndValidate(input)
                    assertTrue(
                        "Empty/whitespace input '$input' should be accepted (0 valid entries ≤ 20)",
                        result.isSuccess
                    )
                }
            }
        }
    }
}
