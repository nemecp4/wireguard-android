/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.ondemand

import android.widget.CheckBox
import android.widget.LinearLayout

/**
 * Manages a dynamic list of checked CheckBox views representing trusted WiFi SSIDs.
 * Each checkbox, when unchecked by the user, triggers removal of that SSID.
 */
class TrustedSsidListManager(
    private val container: LinearLayout,
    private val onRemove: (ssid: String) -> Unit
) {

    /**
     * Rebuilds the checkbox list from the given SSID list.
     * Clears all existing views and creates a checked CheckBox for each SSID.
     */
    fun rebuildList(ssids: List<String>) {
        container.removeAllViews()
        for (ssid in ssids) {
            container.addView(createCheckBox(ssid))
        }
    }

    /**
     * Adds a single SSID checkbox at the end of the list.
     */
    fun addItem(ssid: String) {
        container.addView(createCheckBox(ssid))
    }

    /**
     * Removes the checkbox for the given SSID from the container.
     */
    fun removeItem(ssid: String) {
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            if (child is CheckBox && child.text.toString() == ssid) {
                container.removeViewAt(i)
                return
            }
        }
    }

    private fun createCheckBox(ssid: String): CheckBox {
        return CheckBox(container.context).apply {
            text = ssid
            isChecked = true
            contentDescription = formatContentDescription(ssid, true)
            setOnCheckedChangeListener { _, isChecked ->
                if (!isChecked) {
                    onRemove(ssid)
                }
                contentDescription = formatContentDescription(ssid, isChecked)
            }
        }
    }

    private fun formatContentDescription(ssid: String, checked: Boolean): String {
        val state = if (checked) "checked" else "unchecked"
        return "Network: $ssid, $state"
    }
}
