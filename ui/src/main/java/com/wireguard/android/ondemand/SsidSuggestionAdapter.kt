/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.ondemand

import android.content.Context
import android.widget.ArrayAdapter
import android.widget.Filter

/**
 * A suggestion adapter for WiFi SSIDs used with [MaterialAutoCompleteTextView].
 *
 * Combines known WiFi networks from [WifiNetworkProvider] with substring filtering
 * and exclusion of already-added SSIDs. The adapter re-fetches known networks on
 * demand via [refreshKnownNetworks] (typically called when the input field gains focus).
 *
 * Filtering behavior:
 * - If the constraint is null or blank, all known networks not in the excluded set are shown.
 * - If the constraint is non-blank, only known networks whose SSID contains the constraint
 *   as a case-insensitive substring (and are not in the excluded set) are shown.
 */
class SsidSuggestionAdapter(
    context: Context,
    private val wifiNetworkProvider: WifiNetworkProvider,
    private val getExcludedSsids: () -> List<String>
) : ArrayAdapter<String>(context, android.R.layout.simple_dropdown_item_1line) {

    private var knownNetworks: List<String> = emptyList()

    private val ssidFilter = object : Filter() {
        override fun performFiltering(constraint: CharSequence?): FilterResults {
            val excluded = getExcludedSsids()
            val filtered = if (constraint.isNullOrBlank()) {
                knownNetworks.filter { it !in excluded }
            } else {
                val query = constraint.toString().lowercase()
                knownNetworks.filter { ssid ->
                    ssid !in excluded && ssid.lowercase().contains(query)
                }
            }
            return FilterResults().apply {
                values = filtered
                count = filtered.size
            }
        }

        @Suppress("UNCHECKED_CAST")
        override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
            clear()
            val values = results?.values as? List<String> ?: emptyList()
            addAll(values)
            if (values.isNotEmpty()) {
                notifyDataSetChanged()
            } else {
                notifyDataSetInvalidated()
            }
        }
    }

    /**
     * Refreshes the backing known network list from [WifiNetworkProvider].
     * Should be called when the input field gains focus to ensure up-to-date suggestions.
     */
    fun refreshKnownNetworks() {
        knownNetworks = wifiNetworkProvider.getKnownNetworks()
    }

    override fun getFilter(): Filter = ssidFilter
}
