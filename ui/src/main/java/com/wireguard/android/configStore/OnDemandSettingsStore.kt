/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.configStore

import android.content.Context
import android.util.Log
import com.wireguard.android.ondemand.OnDemandSettings
import com.wireguard.android.ondemand.OnDemandSettingsSerializer
import java.io.File
import java.io.IOException

/**
 * Persistence store for on-demand settings associated with each tunnel.
 * Settings are stored as JSON sidecar files alongside the tunnel configuration.
 */
class OnDemandSettingsStore(private val context: Context) {

    fun load(tunnelName: String): OnDemandSettings {
        val file = fileFor(tunnelName)
        return try {
            if (!file.exists()) {
                return OnDemandSettings.DEFAULT
            }
            val json = file.readText()
            OnDemandSettingsSerializer.deserialize(json)
        } catch (e: IOException) {
            Log.w(TAG, "Failed to read on-demand settings for tunnel $tunnelName", e)
            OnDemandSettings.DEFAULT
        }
    }

    fun save(tunnelName: String, settings: OnDemandSettings) {
        val file = fileFor(tunnelName)
        val json = OnDemandSettingsSerializer.serialize(settings)
        file.writeText(json)
    }

    fun delete(tunnelName: String) {
        val file = fileFor(tunnelName)
        if (file.exists() && !file.delete()) {
            Log.w(TAG, "Failed to delete on-demand settings file for tunnel $tunnelName")
        }
    }

    fun rename(oldName: String, newName: String) {
        val oldFile = fileFor(oldName)
        val newFile = fileFor(newName)
        if (oldFile.exists() && !oldFile.renameTo(newFile)) {
            Log.w(TAG, "Failed to rename on-demand settings file from $oldName to $newName")
        }
    }

    fun enumerate(): Set<String> {
        return context.fileList()
            .filter { it.endsWith(FILE_SUFFIX) }
            .map { it.substring(0, it.length - FILE_SUFFIX.length) }
            .toSet()
    }

    private fun fileFor(tunnelName: String): File {
        return File(context.filesDir, "$tunnelName$FILE_SUFFIX")
    }

    companion object {
        private const val TAG = "WireGuard/OnDemandStore"
        private const val FILE_SUFFIX = ".ondemand.json"
    }
}
