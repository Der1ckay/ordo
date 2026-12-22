/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.FileSystem
import java8.nio.file.FileSystemNotFoundException
import org.junit.Assert.*
import org.junit.Test

class FileSystemCacheMoreTest {
    @Test fun removingADifferentInstanceLeavesTheCachedFileSystemInPlace() {
        val cache = FileSystemCache<String, FileSystem>()
        val cached = JvmTestFileSystems.newFileSystem()
        val different = JvmTestFileSystems.newFileSystem()
        cache.create("key") { cached }

        cache.remove("key", different)

        assertSame(cached, cache["key"])
    }

    @Test fun nullableCacheTreatsANullReferentAsAbsent() {
        val cache = FileSystemCache<String, FileSystem?>()
        assertNull(cache.create("key") { null })
        assertThrows(FileSystemNotFoundException::class.java) { cache["key"] }

        val fileSystem = JvmTestFileSystems.newFileSystem()
        assertSame(fileSystem, cache.getOrCreate("key") { fileSystem })
        assertSame(fileSystem, cache["key"])
    }
}
