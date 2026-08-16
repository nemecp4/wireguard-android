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
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Feature: on-demand-mode, Property 1: Serialization Round-Trip
 *
 * Validates: Requirements 1.5, 2.2, 3.4, 8.1, 8.2, 8.4
 *
 * For any valid OnDemandSettings object (with trustedWifiSsids containing at most 50 entries,
 * each at most 32 characters), serializing it to JSON and then deserializing the result
 * SHALL produce a field-by-field equal OnDemandSettings object.
 */
@OptIn(ExperimentalKotest::class)
class OnDemandSettingsSerializerPropertyTest {

    /**
     * Generator for printable SSID strings with length ≤ 32 characters.
     * Uses printable ASCII characters (0x20..0x7E) to represent valid SSIDs.
     */
    private val arbSsid: Arb<String> = arbitrary { rs ->
        val length = Arb.int(0..OnDemandSettings.MAX_SSID_LENGTH).bind()
        buildString {
            repeat(length) {
                // Printable ASCII range: space (32) through tilde (126)
                append(Arb.int(32..126).bind().toChar())
            }
        }
    }

    /**
     * Generator for valid OnDemandSettings objects.
     * - trustedWifiSsids has 0..50 entries
     * - each SSID is a printable string of at most 32 characters
     */
    private val arbOnDemandSettings: Arb<OnDemandSettings> = arbitrary {
        OnDemandSettings(
            enabled = Arb.boolean().bind(),
            disconnectOnMobile = Arb.boolean().bind(),
            disconnectOnTrustedWifi = Arb.boolean().bind(),
            trustedWifiSsids = Arb.list(arbSsid, 0..OnDemandSettings.MAX_SSID_COUNT).bind()
        )
    }

    @Test
    fun `serialization round-trip preserves all fields`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), arbOnDemandSettings) { settings ->
                val serialized = OnDemandSettingsSerializer.serialize(settings)
                val deserialized = OnDemandSettingsSerializer.deserialize(serialized)
                assertEquals(
                    "Serialization round-trip failed for settings: $settings",
                    settings,
                    deserialized
                )
            }
        }
    }
}
