/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.StandardWatchEventKinds
import java8.nio.file.WatchKey
import java8.nio.file.WatchService
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ByteStringPathCoverageTest {
    @Test fun everyNonParcelPathOperationIsUnsupported() {
        val path = ByteStringPath("raw".toByteString())
        val other = ByteStringPath("other".toByteString())
        val watcher = object : WatchService {
            override fun close() = Unit
            override fun poll(): WatchKey? = null
            override fun poll(timeout: Long, unit: TimeUnit): WatchKey? = null
            override fun take(): WatchKey = throw AssertionError()
        }

        assertThrows(UnsupportedOperationException::class.java) { path.fileSystem }
        assertThrows(UnsupportedOperationException::class.java) { path.isAbsolute }
        assertThrows(UnsupportedOperationException::class.java) { path.root }
        assertThrows(UnsupportedOperationException::class.java) { path.fileName }
        assertThrows(UnsupportedOperationException::class.java) { path.parent }
        assertThrows(UnsupportedOperationException::class.java) { path.nameCount }
        assertThrows(UnsupportedOperationException::class.java) { path.getName(0) }
        assertThrows(UnsupportedOperationException::class.java) { path.subpath(0, 1) }
        assertThrows(UnsupportedOperationException::class.java) { path.startsWith(other) }
        assertThrows(UnsupportedOperationException::class.java) { path.startsWith("r") }
        assertThrows(UnsupportedOperationException::class.java) { path.endsWith(other) }
        assertThrows(UnsupportedOperationException::class.java) { path.endsWith("w") }
        assertThrows(UnsupportedOperationException::class.java) { path.normalize() }
        assertThrows(UnsupportedOperationException::class.java) { path.resolve(other) }
        assertThrows(UnsupportedOperationException::class.java) { path.resolve("other") }
        assertThrows(UnsupportedOperationException::class.java) { path.resolveSibling(other) }
        assertThrows(UnsupportedOperationException::class.java) { path.resolveSibling("other") }
        assertThrows(UnsupportedOperationException::class.java) { path.relativize(other) }
        assertThrows(UnsupportedOperationException::class.java) { path.toUri() }
        assertThrows(UnsupportedOperationException::class.java) { path.toAbsolutePath() }
        assertThrows(UnsupportedOperationException::class.java) { path.toRealPath() }
        assertThrows(UnsupportedOperationException::class.java) { path.toFile() }
        assertThrows(UnsupportedOperationException::class.java) {
            path.register(watcher, arrayOf(StandardWatchEventKinds.ENTRY_CREATE))
        }
        assertThrows(UnsupportedOperationException::class.java) {
            path.register(watcher, StandardWatchEventKinds.ENTRY_CREATE)
        }
        assertThrows(UnsupportedOperationException::class.java) { path.iterator() }
        assertThrows(UnsupportedOperationException::class.java) { path.compareTo(other) }
    }

    @Test fun parcelMetadataThatDoesNotTouchParcelIsStable() {
        assertEquals(0, ByteStringPath("x".toByteString()).describeContents())
        assertEquals(4, ByteStringPath.CREATOR.newArray(4).size)
    }
}
