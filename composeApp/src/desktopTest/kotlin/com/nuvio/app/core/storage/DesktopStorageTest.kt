package com.nuvio.app.core.storage

import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class DesktopStorageTest {
    @Test
    fun failed_strict_writes_leave_the_cached_value_retryable() {
        val directory = Files.createTempDirectory("desktop-storage-test")
        val parent = Files.createFile(directory.resolve("blocked"))
        val file = parent.resolve("preferences.properties")
        try {
            val store = DesktopStorage.Store(file)
            assertFailsWith<IOException> { store.putStringOrThrow("key", "value") }
            assertNull(store.getString("key"))
            Files.delete(parent)
            store.putStringOrThrow("key", "value")
            assertEquals("value", DesktopStorage.Store(file).getString("key"))
            store.putStringOrThrow("key", null)
            assertNull(DesktopStorage.Store(file).getString("key"))
        } finally {
            if (Files.isDirectory(parent)) Files.deleteIfExists(file)
            Files.deleteIfExists(parent)
            Files.deleteIfExists(directory)
        }
    }

    @Test
    fun unchanged_operations_do_not_rewrite_the_store() {
        val directory = Files.createTempDirectory("desktop-storage-test")
        val file = directory.resolve("preferences.properties")
        try {
            val store = DesktopStorage.Store(file)
            store.putString("key", "value")
            val sentinel = FileTime.fromMillis(1_000L)
            Files.setLastModifiedTime(file, sentinel)

            store.putString("key", "value")
            store.remove("missing")
            store.removeAll(listOf("also-missing"))

            assertEquals(sentinel, Files.getLastModifiedTime(file))

            store.putString("key", "updated")

            assertNotEquals(sentinel, Files.getLastModifiedTime(file))
        } finally {
            Files.deleteIfExists(file)
            Files.deleteIfExists(directory)
        }
    }
}
