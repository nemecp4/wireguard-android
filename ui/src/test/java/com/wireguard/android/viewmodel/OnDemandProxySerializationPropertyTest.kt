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
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Feature: wifi-list-ux, Property 4: Serialization Round-Trip
 *
 * Validates: Requirements 5.4, 5.5
 *
 * For any list of valid SSIDs (each at most 32 characters, at most 20 entries,
 * no entry is empty or whitespace-only, no entry contains commas), serializing the list
 * to a comma-separated string and then parsing it back (splitting on commas, trimming,
 * discarding empties) SHALL produce the same list.
 */
@OptIn(ExperimentalKotest::class)
class OnDemandProxySerializationPropertyTest {

    /**
     * Generator for a single valid SSID entry: 1–32 printable ASCII chars excluding comma.
     * Uses chars in range 33..126 (printable, non-space) excluding 44 (comma).
     * This ensures entries are non-empty, not whitespace-only, and contain no commas.
     */
    private val arbSsid: Arb<String> = arbitrary {
        val length = Arb.int(1..32).bind()
        buildString {
            repeat(length) {
                // Printable ASCII 33..126 excluding comma (44)
                var code = Arb.int(33..125).bind() // 33..125 gives 93 options
                if (code >= 44) code++ // shift 44..125 to 45..126, skipping comma
                append(code.toChar())
            }
        }
    }

    /**
     * Generator for a valid SSID list: 0–20 entries, each a valid SSID.
     */
    private val arbSsidList: Arb<List<String>> = Arb.list(arbSsid, 0..20)

    @Test
    fun `serialization round-trip preserves SSID list`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbSsidList) { originalList ->
                // Serialize: join with ", "
                val serialized = originalList.joinToString(", ")

                // Parse back: create an OnDemandProxy, set the serialized string, read back
                val proxy = OnDemandProxy()
                proxy.trustedWifiSsids = serialized
                val parsedList = proxy.getTrustedSsidList()

                assertEquals(
                    "Round-trip failed: original=$originalList, serialized='$serialized', parsed=$parsedList",
                    originalList,
                    parsedList
                )
            }
        }
    }
}
