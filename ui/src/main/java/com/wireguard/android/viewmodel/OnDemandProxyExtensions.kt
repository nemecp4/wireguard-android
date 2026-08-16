/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.viewmodel

import com.wireguard.android.ondemand.SsidMatcher

/**
 * Maximum number of trusted WiFi SSIDs allowed in the UI list.
 */
private const val MAX_UI_SSID_COUNT = 20

/**
 * Maximum length of a single SSID entry.
 */
private const val MAX_SSID_LENGTH = 32

/**
 * Result of attempting to add an SSID to the trusted list.
 */
enum class AddSsidResult {
    ADDED,
    DUPLICATE,
    EMPTY,
    AT_LIMIT
}

/**
 * Returns the current trusted WiFi SSIDs as a parsed, normalized list.
 * Splits the comma-separated [OnDemandProxy.trustedWifiSsids] string and normalizes
 * via [SsidMatcher.normalize] (trims whitespace, discards empty entries).
 */
fun OnDemandProxy.getTrustedSsidList(): List<String> =
    SsidMatcher.normalize(trustedWifiSsids.split(","))

/**
 * Adds an SSID to the trusted list if not already present and under the max count.
 *
 * The input is trimmed before validation. Returns:
 * - [AddSsidResult.EMPTY] if the trimmed input is empty
 * - [AddSsidResult.DUPLICATE] if the trimmed input already exists in the list (case-sensitive)
 * - [AddSsidResult.AT_LIMIT] if the list already contains [MAX_UI_SSID_COUNT] entries
 * - [AddSsidResult.ADDED] if the entry was successfully appended
 *
 * On success, the [OnDemandProxy.trustedWifiSsids] property is updated and
 * data-binding observers are notified via the setter.
 */
fun OnDemandProxy.addTrustedSsid(ssid: String): AddSsidResult {
    val trimmed = ssid.trim()
    if (trimmed.isEmpty()) {
        return AddSsidResult.EMPTY
    }

    val currentList = getTrustedSsidList()

    if (currentList.size >= MAX_UI_SSID_COUNT) {
        return AddSsidResult.AT_LIMIT
    }

    // Case-sensitive duplicate check per requirement 2.5
    if (currentList.contains(trimmed)) {
        return AddSsidResult.DUPLICATE
    }

    val newList = currentList + trimmed
    trustedWifiSsids = newList.joinToString(", ")
    return AddSsidResult.ADDED
}

/**
 * Removes an SSID from the trusted list.
 *
 * Returns true if the entry was found and removed, false otherwise.
 * On success, the [OnDemandProxy.trustedWifiSsids] property is updated and
 * data-binding observers are notified via the setter.
 */
fun OnDemandProxy.removeTrustedSsid(ssid: String): Boolean {
    val currentList = getTrustedSsidList()
    val newList = currentList.filter { it != ssid }

    if (newList.size == currentList.size) {
        return false
    }

    trustedWifiSsids = newList.joinToString(", ")
    return true
}
