/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.configStore

import android.content.Context
import com.wireguard.android.ondemand.OnDemandSettings
import io.mockk.every
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/**
 * Unit tests for OnDemandSettingsStore.
 *
 * Validates: Requirements 5.1, 5.2, 5.3, 5.4, 5.5, 5.6
 */
class OnDemandSettingsStoreTest {

    private lateinit var tempDir: File
    private lateinit var context: Context
    private lateinit var store: OnDemandSettingsStore

    @Before
    fun setUp() {
        tempDir = createTempDirectory("ondemand_test").toFile()
        context = mockk()
        every { context.filesDir } returns tempDir
        every { context.fileList() } answers { tempDir.list() ?: emptyArray() }
        store = OnDemandSettingsStore(context)
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    /**
     * Test that loading settings for a tunnel with no file returns DEFAULT settings.
     * Validates: Requirement 5.3
     */
    @Test
    fun `load with missing file returns DEFAULT settings`() {
        val result = store.load("nonexistent-tunnel")
        assertEquals(OnDemandSettings.DEFAULT, result)
    }

    /**
     * Test that saving and then loading produces the same settings.
     * Validates: Requirements 5.1, 5.2
     */
    @Test
    fun `save then load produces same settings`() {
        val settings = OnDemandSettings(
            enabled = true,
            disconnectOnMobile = true,
            disconnectOnTrustedWifi = true,
            trustedWifiSsids = listOf("HomeWiFi", "OfficeNet")
        )

        store.save("my-tunnel", settings)
        val loaded = store.load("my-tunnel")

        assertEquals(settings, loaded)
    }

    /**
     * Test that saving default settings and loading them back works correctly.
     * Validates: Requirements 5.1, 5.2
     */
    @Test
    fun `save default settings then load returns default`() {
        store.save("default-tunnel", OnDemandSettings.DEFAULT)
        val loaded = store.load("default-tunnel")
        assertEquals(OnDemandSettings.DEFAULT, loaded)
    }

    /**
     * Test that delete removes the on-demand settings file.
     * Validates: Requirements 5.4, 5.5
     */
    @Test
    fun `delete removes the file`() {
        val settings = OnDemandSettings(enabled = true, disconnectOnMobile = true)
        store.save("tunnel-to-delete", settings)

        // Verify file exists
        val file = File(tempDir, "tunnel-to-delete.ondemand.json")
        assertTrue("File should exist after save", file.exists())

        store.delete("tunnel-to-delete")

        assertFalse("File should not exist after delete", file.exists())
        assertEquals(
            "Loading deleted tunnel should return DEFAULT",
            OnDemandSettings.DEFAULT,
            store.load("tunnel-to-delete")
        )
    }

    /**
     * Test that deleting a non-existent file does not throw.
     * Validates: Requirement 5.5
     */
    @Test
    fun `delete non-existent file does not throw`() {
        // Should not throw any exception
        store.delete("no-such-tunnel")
    }

    /**
     * Test that rename moves the file correctly.
     * Validates: Requirement 5.6
     */
    @Test
    fun `rename moves the file correctly`() {
        val settings = OnDemandSettings(
            enabled = true,
            disconnectOnMobile = false,
            disconnectOnTrustedWifi = true,
            trustedWifiSsids = listOf("MyNetwork")
        )
        store.save("old-name", settings)

        val oldFile = File(tempDir, "old-name.ondemand.json")
        val newFile = File(tempDir, "new-name.ondemand.json")
        assertTrue("Old file should exist before rename", oldFile.exists())

        store.rename("old-name", "new-name")

        assertFalse("Old file should not exist after rename", oldFile.exists())
        assertTrue("New file should exist after rename", newFile.exists())
        assertEquals(
            "Loading new name should return original settings",
            settings,
            store.load("new-name")
        )
    }

    /**
     * Test that renaming a non-existent file does not throw.
     * Validates: Requirement 5.6
     */
    @Test
    fun `rename non-existent file does not throw`() {
        // Should not throw any exception
        store.rename("ghost", "phantom")
        assertFalse(File(tempDir, "phantom.ondemand.json").exists())
    }

    /**
     * Test that enumerate returns tunnel names with on-demand settings.
     * Validates: Requirements 5.1, 5.2
     */
    @Test
    fun `enumerate returns tunnel names with on-demand files`() {
        store.save("tunnel-a", OnDemandSettings(enabled = true))
        store.save("tunnel-b", OnDemandSettings(enabled = false))

        val names = store.enumerate()

        assertEquals(setOf("tunnel-a", "tunnel-b"), names)
    }

    /**
     * Test that enumerate returns empty set when no files exist.
     */
    @Test
    fun `enumerate returns empty set when no files exist`() {
        val names = store.enumerate()
        assertTrue(names.isEmpty())
    }
}
