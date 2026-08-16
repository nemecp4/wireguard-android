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
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Feature: on-demand-mode, Property 2: Malformed Input Returns Defaults
 *
 * Validates: Requirements 5.3, 8.3
 *
 * For any string that is not valid JSON or is valid JSON but missing any of the four required
 * fields (enabled, disconnectOnMobile, disconnectOnTrustedWifi, trustedWifiSsids) or has any
 * field with an incorrect type, deserializing it SHALL return OnDemandSettings.DEFAULT.
 */
@OptIn(ExperimentalKotest::class)
class OnDemandSettingsMalformedInputPropertyTest {

    /**
     * Generator for random non-JSON strings.
     * Produces arbitrary strings that are unlikely to be valid JSON.
     */
    private val arbNonJsonString: Arb<String> = arbitrary {
        val kind = Arb.int(0..4).bind()
        when (kind) {
            0 -> "" // empty string
            1 -> Arb.string(1..100).bind() // random string
            2 -> "not json at all: ${Arb.string(1..50).bind()}"
            3 -> "{incomplete json" // unclosed brace
            else -> "[1, 2, 3]" // valid JSON but array, not object with required fields
        }
    }

    /**
     * Generator for valid JSON objects missing one or more required fields.
     * Randomly omits at least one of the four required fields.
     */
    private val arbJsonMissingFields: Arb<String> = arbitrary {
        val json = JSONObject()
        val includeEnabled = Arb.boolean().bind()
        val includeDisconnectOnMobile = Arb.boolean().bind()
        val includeDisconnectOnTrustedWifi = Arb.boolean().bind()
        val includeTrustedWifiSsids = Arb.boolean().bind()

        // Ensure at least one field is missing
        val allIncluded = includeEnabled && includeDisconnectOnMobile &&
            includeDisconnectOnTrustedWifi && includeTrustedWifiSsids

        val fieldToOmit = if (allIncluded) {
            Arb.int(0..3).bind()
        } else {
            -1 // at least one is already missing
        }

        if (includeEnabled && fieldToOmit != 0) json.put("enabled", Arb.boolean().bind())
        if (includeDisconnectOnMobile && fieldToOmit != 1) json.put("disconnectOnMobile", Arb.boolean().bind())
        if (includeDisconnectOnTrustedWifi && fieldToOmit != 2) json.put("disconnectOnTrustedWifi", Arb.boolean().bind())
        if (includeTrustedWifiSsids && fieldToOmit != 3) json.put("trustedWifiSsids", JSONArray())

        json.toString()
    }

    /**
     * Generator for valid JSON objects where at least one field has an incorrect type.
     * All four fields are present but at least one has the wrong type.
     */
    private val arbJsonWrongTypes: Arb<String> = arbitrary {
        val json = JSONObject()
        val fieldToCorrupt = Arb.int(0..3).bind()

        // enabled: should be Boolean, corrupt to something else
        if (fieldToCorrupt == 0) {
            val wrongType = Arb.element("true", "1", "yes", "null").bind()
            json.put("enabled", wrongType)
        } else {
            json.put("enabled", Arb.boolean().bind())
        }

        // disconnectOnMobile: should be Boolean
        if (fieldToCorrupt == 1) {
            val wrongType = Arb.element("true", 1, 0, "false").bind()
            json.put("disconnectOnMobile", wrongType)
        } else {
            json.put("disconnectOnMobile", Arb.boolean().bind())
        }

        // disconnectOnTrustedWifi: should be Boolean
        if (fieldToCorrupt == 2) {
            val wrongType = Arb.element("yes", 1, 0.5, "no").bind()
            json.put("disconnectOnTrustedWifi", wrongType)
        } else {
            json.put("disconnectOnTrustedWifi", Arb.boolean().bind())
        }

        // trustedWifiSsids: should be JSONArray
        if (fieldToCorrupt == 3) {
            val wrongType = Arb.element("[]", "HomeWifi,Office", true, 42).bind()
            json.put("trustedWifiSsids", wrongType)
        } else {
            json.put("trustedWifiSsids", JSONArray())
        }

        json.toString()
    }

    /**
     * Combined generator that produces any type of malformed input.
     */
    private val arbMalformedInput: Arb<String> = arbitrary {
        val category = Arb.int(0..2).bind()
        when (category) {
            0 -> arbNonJsonString.bind()
            1 -> arbJsonMissingFields.bind()
            else -> arbJsonWrongTypes.bind()
        }
    }

    @Test
    fun `malformed input returns default settings`(): Unit = runBlocking {
        checkAll(PropTestConfig(iterations = 100), arbMalformedInput) { input ->
            val result = OnDemandSettingsSerializer.deserialize(input)
            assertEquals(
                "Expected DEFAULT for malformed input: $input",
                OnDemandSettings.DEFAULT,
                result
            )
        }
    }
}
