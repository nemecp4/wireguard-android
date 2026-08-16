/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.ondemand

/**
 * Utility for matching WiFi SSIDs against a trusted list and validating SSID input.
 */
object SsidMatcher {

    private const val MAX_UI_SSID_COUNT = 20
    private const val MAX_SSID_LENGTH = 32

    /**
     * Checks whether the given [ssid] matches any entry in the [trustedList].
     *
     * Each entry in the trusted list is trimmed of leading/trailing whitespace and entries
     * that are empty after trimming are discarded. Matching is case-sensitive.
     *
     * Returns false if no valid entries remain after normalization.
     */
    fun matches(ssid: String, trustedList: List<String>): Boolean {
        return normalize(trustedList).contains(ssid)
    }

    /**
     * Parses a comma-separated string of SSIDs and validates the result.
     *
     * Validation rules:
     * - Maximum of 20 entries after trimming and discarding empty entries
     * - Each entry must be at most 32 characters after trimming
     *
     * Returns [Result.success] with the normalized list on valid input,
     * or [Result.failure] with an [IllegalArgumentException] describing the violation.
     */
    fun parseAndValidate(commaSeparated: String): Result<List<String>> {
        val entries = normalize(commaSeparated.split(","))

        if (entries.size > MAX_UI_SSID_COUNT) {
            return Result.failure(
                IllegalArgumentException("Too many SSID entries: ${entries.size} exceeds maximum of $MAX_UI_SSID_COUNT")
            )
        }

        val tooLong = entries.firstOrNull { it.length > MAX_SSID_LENGTH }
        if (tooLong != null) {
            return Result.failure(
                IllegalArgumentException("SSID entry exceeds maximum length of $MAX_SSID_LENGTH characters: \"$tooLong\"")
            )
        }

        return Result.success(entries)
    }

    /**
     * Normalizes the trusted list by trimming whitespace from each entry and
     * discarding entries that are empty after trimming.
     */
    fun normalize(trustedList: List<String>): List<String> {
        return trustedList.map { it.trim() }.filter { it.isNotEmpty() }
    }
}
