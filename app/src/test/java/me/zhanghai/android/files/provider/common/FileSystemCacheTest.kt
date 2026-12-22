/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.FileSystem
import java8.nio.file.FileSystemAlreadyExistsException
import java8.nio.file.FileSystemNotFoundException
import org.junit.Assert.*
import org.junit.Test

class FileSystemCacheTest {
    private val fileSystem: FileSystem
        get() = JvmTestFileSystems.path("/").fileSystem

    @Test fun getOrCreateReturnsExistingInstanceAndRunsCreatorOnce() {
        val cache = FileSystemCache<String, FileSystem>()
        var creations = 0
        val first = cache.getOrCreate("key") { creations++; fileSystem }
        val second = cache.getOrCreate("key") { creations++; error("must not run") }
        assertSame(first, second)
        assertEquals(1, creations)
        assertSame(first, cache["key"])
    }

    @Test fun createRejectsDuplicateAndRemoveChecksInstance() {
        val cache = FileSystemCache<String, FileSystem>()
        val value = cache.create("key") { fileSystem }
        assertThrows(FileSystemAlreadyExistsException::class.java) { cache.create("key") { fileSystem } }
        cache.remove("key", value)
        assertThrows(FileSystemNotFoundException::class.java) { cache["key"] }
    }

    @Test fun removeMissingKeyIsHarmless() {
        val cache = FileSystemCache<String, FileSystem>()
        cache.remove("missing", fileSystem)
        assertThrows(FileSystemNotFoundException::class.java) { cache["missing"] }
    }
}
