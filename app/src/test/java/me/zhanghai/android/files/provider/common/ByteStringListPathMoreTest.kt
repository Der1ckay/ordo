/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ByteStringListPathMoreTest {
    private val fileSystem = JvmTestFileSystems.newFileSystem()
    private fun path(value: String) = fileSystem.getPath(value)

    @Test fun relativePathBecomesAbsoluteAgainstDefaultDirectoryAndUriDefaultsAreUsed() {
        val relative = path("alpha/beta")
        val absolute = relative.toAbsolutePath()

        assertTrue(absolute.isAbsolute)
        assertEquals(File("").absoluteFile.resolve("alpha/beta").path, absolute.toString())
        assertEquals("jvmtest", relative.toUri().scheme)
        assertNull(relative.toUri().authority)
        assertNull(relative.toUri().query)
        assertNull(relative.toUri().fragment)
        assertEquals(absolute.toString(), relative.toUri().path)
        assertSame(absolute, absolute.toAbsolutePath())
    }

    @Test fun leadingParentSegmentsRemainOnRelativePaths() {
        assertEquals("../../b", path("../a/../../b").normalize().toString())
        assertEquals("../..", path("../..").normalize().toString())
        assertEquals("", path(".").normalize().toString())
    }

    @Test fun nameAndSubpathBoundsAreCheckedByTheBackingSegmentList() {
        val value = path("a/b")
        assertThrows(IndexOutOfBoundsException::class.java) { value.getName(-1) }
        assertThrows(IndexOutOfBoundsException::class.java) { value.getName(2) }
        assertThrows(IndexOutOfBoundsException::class.java) { value.subpath(-1, 1) }
        assertThrows(IndexOutOfBoundsException::class.java) { value.subpath(0, 3) }
        assertThrows(IllegalStateException::class.java) { value.subpath(1, 1) }
    }

    @Test fun equalityPrefixSuffixAndOrderingRespectPathTypeAndFileSystem() {
        val value = path("a/b")
        val otherFileSystemPath = JvmTestFileSystems.newFileSystem().getPath("a/b")
        val otherPathType = ByteStringPath("a/b".toByteString())

        assertNotEquals(value, otherFileSystemPath)
        assertFalse(value.startsWith(otherFileSystemPath))
        assertFalse(value.endsWith(otherFileSystemPath))
        assertFalse(value.startsWith(otherPathType))
        assertFalse(value.endsWith(otherPathType))
        assertThrows(ClassCastException::class.java) { value.compareTo(otherPathType) }
        assertTrue(path("a/${0xFF.toChar()}") < path("b/a"))
    }

    @Test fun absoluteRelativeRelativizeMismatchIsRejectedInBothDirections() {
        assertThrows(IllegalArgumentException::class.java) {
            path("/absolute").relativize(path("relative"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            path("relative").relativize(path("/absolute"))
        }
    }

    @Test fun byteStringAndStringRepresentationsAreCachedAndPreserveRawBytes() {
        val value = path("a/b")
        val firstBytes = value.toByteString()
        val firstString = value.toString()

        assertSame(firstBytes, value.toByteString())
        assertSame(firstString, value.toString())
        assertArrayEquals("a/b".toByteArray(), firstBytes.toBytes())
        assertEquals(listOf("a", "b"), value.nameByteStrings.map { it.toString() })
        val iterator = value.nameByteStrings.iterator()
        iterator.next()
        iterator.next()
        assertThrows(NoSuchElementException::class.java) { iterator.next() }
    }
}
