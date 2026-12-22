/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.ProviderMismatchException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ByteStringListPathCoverageTest {
    @Test fun byteStringConveniencesAndIdentityBranchesPreservePathSemantics() {
        val path = JvmTestFileSystems.path("/coverage/alpha/beta") as JvmTestPath

        assertEquals("beta", path.fileNameByteString!!.toString())
        assertTrue(path.startsWith(path))
        assertTrue(path.startsWith("/coverage".toByteString()))
        assertTrue(path.endsWith(path))
        assertTrue(path.endsWith("alpha/beta".toByteString()))
        assertEquals("/coverage/alpha/peer", path.resolveSibling("peer".toByteString()).toString())
        assertFalse(path.equals(ByteStringPath(path.toByteString())))
        assertEquals(0, path.describeContents())
    }

    @Test fun resolveAndRelativizeRejectAPathFromAnotherProvider() {
        val path = JvmTestFileSystems.path("/coverage/base")
        val other = JvmTestFileSystems.newFileSystem().getPath("/coverage/other")

        assertThrows(ProviderMismatchException::class.java) { path.resolve(other) }
        assertThrows(ProviderMismatchException::class.java) { path.relativize(other) }
        assertThrows(ClassCastException::class.java) { path.compareTo(other) }
    }

    @Test fun resolveRequiresSameFileSystemEvenWhenProviderIsShared() {
        val provider = JvmTestFileSystemProvider()
        val firstFileSystem = JvmTestFileSystem(provider)
        val secondFileSystem = JvmTestFileSystem(provider)
        provider.fileSystem = firstFileSystem
        val first = firstFileSystem.getPath("/coverage/first")
        val second = secondFileSystem.getPath("/coverage/second")

        val exception = assertThrows(IllegalArgumentException::class.java) { first.resolve(second) }
        assertEquals("The other path must have the same file system as this path", exception.message)
    }

    @Test fun relativizeRequiresSameFileSystemEvenWhenProviderIsShared() {
        val provider = JvmTestFileSystemProvider()
        val firstFileSystem = JvmTestFileSystem(provider)
        val secondFileSystem = JvmTestFileSystem(provider)
        provider.fileSystem = firstFileSystem
        val first = firstFileSystem.getPath("/coverage/first")
        val second = secondFileSystem.getPath("/coverage/second")

        val exception = assertThrows(IllegalArgumentException::class.java) { first.relativize(second) }
        assertEquals("The other path must have the same file system as this path", exception.message)
    }

    @Test fun resolvingAnAbsolutePathReturnsThatExactPath() {
        val base = JvmTestFileSystems.path("/coverage/base")
        val absolute = JvmTestFileSystems.path("/coverage/absolute")

        assertSame(absolute, base.resolve(absolute))
    }
}
