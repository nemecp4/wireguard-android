/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.ondemand

import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.experimental.categories.Category

/**
 * Feature: on-demand-mode, Property 3: Unrecognized Fields Ignored
 *
 * For any valid JSON that contains all four required fields with correct types
 * plus any number of additional unrecognized fields, deserializing it SHALL produce
 * the same OnDemandSettings object as deserializing the JSON with only the four
 * recognized fields.
 *
 * Validates: Requirements 8.5
 */
interface OnDemandModeProperty3

@Category(OnDemandModeProperty3::class)
class OnDemandSettingsUnrecognizedFieldsPropertyTest {

    private val validSettingsArb: Arb<OnDemandSettings> = arbitrary {
        val enabled = Arb.boolean().bind()
        val disconnectOnMobile = Arb.boolean().bind()
        val disconnectOnTrustedWifi = Arb.boolean().bind()
        val ssids = Arb.list(
            Arb.string(0..OnDemandSettings.MAX_SSID_LENGTH),
            0..OnDemandSettings.MAX_SSID_COUNT
        ).bind()
        OnDemandSettings(
            enabled = enabled,
            disconnectOnMobile = disconnectOnMobile,
            disconnectOnTrustedWifi = disconnectOnTrustedWifi,
            trustedWifiSsids = ssids
        )
    }

    private val extraFieldValueArb: Arb<Any> = arbitrary {
        when (Arb.int(0..4).bind()) {
            0 -> Arb.string(0..50).bind()
            1 -> Arb.int().bind()
            2 -> Arb.double().bind()
            3 -> Arb.boolean().bind()
            else -> {
                // Nested object or array
                if (Arb.boolean().bind()) {
                    val arr = JSONArray()
                    val items = Arb.list(Arb.string(0..20), 0..5).bind()
                    items.forEach { arr.put(it) }
                    arr
                } else {
                    val obj = JSONObject()
                    val key = Arb.string(1..10).bind()
                    obj.put(key, Arb.int().bind())
                    obj
                }
            }
        }
    }

    private val extraFieldsArb: Arb<Map<String, Any>> = arbitrary {
        val count = Arb.int(1..10).bind()
        val fields = mutableMapOf<String, Any>()
        repeat(count) {
            val key = "extra_" + Arb.string(1..15).bind()
            val value = extraFieldValueArb.bind()
            fields[key] = value
        }
        fields
    }

    /**
     * Property 3: Unrecognized Fields Ignored
     *
     * Validates: Requirements 8.5
     */
    @Test
    fun `unrecognized fields in JSON are ignored during deserialization`() {
        runBlocking {
            checkAll(PropTestConfig(iterations = 100), validSettingsArb, extraFieldsArb) { settings, extraFields ->
                // Serialize the valid settings to JSON
                val baseJson = OnDemandSettingsSerializer.serialize(settings)

                // Inject random extra fields into the JSON object
                val jsonWithExtras = JSONObject(baseJson)
                for ((key, value) in extraFields) {
                    jsonWithExtras.put(key, value)
                }
                val modifiedJsonString = jsonWithExtras.toString()

                // Deserialize both the original and the modified JSON
                val fromBase = OnDemandSettingsSerializer.deserialize(baseJson)
                val fromModified = OnDemandSettingsSerializer.deserialize(modifiedJsonString)

                // Both should produce the same OnDemandSettings
                assert(fromBase == fromModified) {
                    "Deserialization with extra fields should produce the same result.\n" +
                        "Base JSON: $baseJson\n" +
                        "Modified JSON: $modifiedJsonString\n" +
                        "From base: $fromBase\n" +
                        "From modified: $fromModified"
                }

                // Also verify that the deserialized result equals the original settings
                assert(fromModified == settings) {
                    "Deserialized settings should equal original settings.\n" +
                        "Original: $settings\n" +
                        "Deserialized: $fromModified"
                }
            }
        }
    }
}
