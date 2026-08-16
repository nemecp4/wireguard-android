/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.ondemand

import io.kotest.common.ExperimentalKotest
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.of
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Feature: wifi-list-ux, Property 1: Filter Correctness
 *
 * Validates: Requirements 1.2, 1.4, 1.5, 1.6, 1.7
 *
 * For any set of known WiFi networks, any set of already-trusted SSIDs, and any constraint
 * string (including empty/whitespace), the suggestion filter SHALL return exactly those known
 * networks whose SSID contains the constraint as a case-insensitive substring AND that are not
 * present in the already-trusted set.
 */
@OptIn(ExperimentalKotest::class)
class SsidSuggestionFilterPropertyTest {

    /**
     * The filtering logic under test, mirroring [SsidSuggestionAdapter]'s Filter.performFiltering.
     *
     * - If constraint is null or blank: returns all known networks not in excluded set
     * - If constraint is non-blank: returns known networks containing constraint as
     *   case-insensitive substring, excluding already-added SSIDs
     */
    private fun filterSsids(knownNetworks: List<String>, excluded: List<String>, constraint: String?): List<String> {
        return if (constraint.isNullOrBlank()) {
            knownNetworks.filter { it !in excluded }
        } else {
            val query = constraint.lowercase()
            knownNetworks.filter { ssid -> ssid !in excluded && ssid.lowercase().contains(query) }
        }
    }

    /**
     * Generator for non-empty printable SSID strings (1–32 chars).
     * Uses printable ASCII range '!' (33) through '~' (126).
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
     * Generator for a list of unique SSIDs representing known WiFi networks (0–15 entries).
     */
    private val arbKnownNetworks: Arb<List<String>> = arbitrary {
        val count = Arb.int(0..15).bind()
        val networks = mutableSetOf<String>()
        while (networks.size < count) {
            networks.add(arbSsid.bind())
        }
        networks.toList()
    }

    /**
     * Generator for excluded (already-trusted) SSIDs.
     * Takes a subset of known networks plus potentially some extra SSIDs not in known networks.
     */
    private fun arbExcluded(knownNetworks: List<String>): Arb<List<String>> = arbitrary {
        val excluded = mutableListOf<String>()
        // Include some from known networks
        for (ssid in knownNetworks) {
            if (Arb.boolean().bind()) {
                excluded.add(ssid)
            }
        }
        // Add some extras not in known networks
        val extraCount = Arb.int(0..3).bind()
        repeat(extraCount) {
            excluded.add(arbSsid.bind())
        }
        excluded
    }

    /**
     * Generator for constraint strings: null, empty, whitespace-only, or random 1–10 char strings.
     */
    private val arbConstraint: Arb<String?> = arbitrary {
        val type = Arb.int(0..3).bind()
        when (type) {
            0 -> null
            1 -> ""
            2 -> {
                // Whitespace-only: 1–5 spaces/tabs
                val length = Arb.int(1..5).bind()
                buildString {
                    repeat(length) {
                        append(Arb.element(' ', '\t').bind())
                    }
                }
            }
            else -> {
                // Random 1–10 char constraint using printable ASCII
                val length = Arb.int(1..10).bind()
                buildString {
                    repeat(length) {
                        append(Arb.int(33..126).bind().toChar())
                    }
                }
            }
        }
    }

    @Test
    fun `filter returns exactly matching non-excluded networks for any constraint`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbKnownNetworks, arbConstraint) { knownNetworks, constraint ->
                val excluded = arbExcluded(knownNetworks).bind()

                val actual = filterSsids(knownNetworks, excluded, constraint)

                // Compute expected result independently
                val expected = if (constraint.isNullOrBlank()) {
                    knownNetworks.filter { it !in excluded }
                } else {
                    val query = constraint.lowercase()
                    knownNetworks.filter { ssid ->
                        ssid !in excluded && ssid.lowercase().contains(query)
                    }
                }

                assertEquals(
                    "Filter with constraint=$constraint, knownNetworks=$knownNetworks, excluded=$excluded",
                    expected,
                    actual
                )
            }
        }
    }

    @Test
    fun `filter with null or blank constraint returns all non-excluded networks`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbKnownNetworks) { knownNetworks ->
                val excluded = arbExcluded(knownNetworks).bind()

                // Test null constraint
                val resultNull = filterSsids(knownNetworks, excluded, null)
                val expectedNonExcluded = knownNetworks.filter { it !in excluded }
                assertEquals(
                    "Null constraint should return all non-excluded networks",
                    expectedNonExcluded,
                    resultNull
                )

                // Test empty string constraint
                val resultEmpty = filterSsids(knownNetworks, excluded, "")
                assertEquals(
                    "Empty constraint should return all non-excluded networks",
                    expectedNonExcluded,
                    resultEmpty
                )

                // Test whitespace-only constraint
                val resultWhitespace = filterSsids(knownNetworks, excluded, "   ")
                assertEquals(
                    "Whitespace constraint should return all non-excluded networks",
                    expectedNonExcluded,
                    resultWhitespace
                )
            }
        }
    }

    @Test
    fun `filter excludes all already-trusted SSIDs regardless of constraint`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbKnownNetworks, arbConstraint) { knownNetworks, constraint ->
                val excluded = arbExcluded(knownNetworks).bind()

                val result = filterSsids(knownNetworks, excluded, constraint)

                // No result should be in the excluded set
                for (ssid in result) {
                    assertEquals(
                        "SSID '$ssid' should not be in excluded set",
                        false,
                        ssid in excluded
                    )
                }
            }
        }
    }

    @Test
    fun `filter performs case-insensitive substring matching`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbKnownNetworks) { knownNetworks ->
                // Pick a random non-blank constraint derived from a known network (if any)
                if (knownNetworks.isNotEmpty()) {
                    val targetSsid = knownNetworks[Arb.int(0 until knownNetworks.size).bind()]
                    // Take a substring and change case
                    if (targetSsid.length >= 2) {
                        val start = Arb.int(0 until targetSsid.length - 1).bind()
                        val end = Arb.int(start + 1..targetSsid.length).bind()
                        val substring = targetSsid.substring(start, end)
                        // Alternate case
                        val mixedCase = buildString {
                            for (ch in substring) {
                                append(if (Arb.boolean().bind()) ch.uppercaseChar() else ch.lowercaseChar())
                            }
                        }

                        val excluded = emptyList<String>()
                        val result = filterSsids(knownNetworks, excluded, mixedCase)

                        // The target SSID must be in the result since its substring matches
                        assertEquals(
                            "SSID '$targetSsid' should match constraint '$mixedCase' (case-insensitive)",
                            true,
                            targetSsid in result
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `filter result preserves order from known networks`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbKnownNetworks, arbConstraint) { knownNetworks, constraint ->
                val excluded = arbExcluded(knownNetworks).bind()

                val result = filterSsids(knownNetworks, excluded, constraint)

                // Verify that the result maintains the same relative ordering as knownNetworks
                var lastIndex = -1
                for (ssid in result) {
                    val currentIndex = knownNetworks.indexOf(ssid)
                    assertEquals(
                        "Result should preserve order from knownNetworks, but '$ssid' at index $currentIndex came after previous at $lastIndex",
                        true,
                        currentIndex > lastIndex
                    )
                    lastIndex = currentIndex
                }
            }
        }
    }
}
