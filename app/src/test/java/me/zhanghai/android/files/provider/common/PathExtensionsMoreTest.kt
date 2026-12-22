/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.nio.ByteBuffer
import java8.nio.file.AccessMode
import java8.nio.file.NoSuchFileException
import java8.nio.file.OpenOption
import java8.nio.file.ProviderMismatchException
import java8.nio.file.StandardOpenOption
import java8.nio.file.attribute.BasicFileAttributeView
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PathExtensionsMoreTest {
    @get:Rule val folder = TemporaryFolder()

    private fun path(name: String) = JvmTestFileSystems.path(folder.root.resolve(name))

    @Test fun accessProviderAndBasicAttributeViewDelegateToThePathProvider() {
        val file = path("file.txt").createFile()

        file.checkAccess()
        file.checkAccess(AccessMode.READ, AccessMode.WRITE)
        assertSame(file.fileSystem.provider(), file.provider)
        val view = file.getFileAttributeView(BasicFileAttributeView::class.java)
        assertNotNull(view)
        assertEquals("basic", view!!.name())
        assertEquals(0L, view.readAttributes().size())
        assertThrows(NoSuchFileException::class.java) {
            path("missing").checkAccess(AccessMode.READ)
        }
    }

    @Test fun byteChannelSetOverloadReadsWritesPositionsAndTruncates() {
        val file = path("channel.bin").createFile()
        val options = setOf<OpenOption>(
            StandardOpenOption.READ, StandardOpenOption.WRITE
        )

        file.newByteChannel(options).use { channel ->
            assertEquals(3, channel.write(ByteBuffer.wrap(byteArrayOf(1, 2, 3))))
            assertSame(channel, channel.position(1))
            val byte = ByteBuffer.allocate(1)
            assertEquals(1, channel.read(byte))
            assertEquals(2.toByte(), byte.array()[0])
            assertSame(channel, channel.truncate(2))
            assertEquals(2, channel.size())
        }
    }

    @Test fun resolveForeignHandlesSameProviderEmptyPathAndRejectsNonListPaths() {
        val base = path("base")
        assertEquals(base.resolve("child"), base.resolveForeign(base.fileSystem.getPath("child")))
        val otherFileSystem = JvmTestFileSystems.newFileSystem()
        val empty = otherFileSystem.getPath("x/..").normalize()
        assertSame(base, base.resolveForeign(empty))
        assertSame(base, base.asByteStringListPath())
        assertThrows(ProviderMismatchException::class.java) {
            base.resolveForeign(ByteStringPath("child".toByteString()))
        }
        assertThrows(ProviderMismatchException::class.java) {
            ByteStringPath("child".toByteString()).asByteStringListPath()
        }
    }

    @Test fun unsupportedMetadataOperationsFailInsteadOfSilentlyDoingNothing() {
        val file = path("metadata.txt").createFile()

        assertThrows(UnsupportedOperationException::class.java) { file.getFileStore() }
        assertThrows(UnsupportedOperationException::class.java) { file.getMode() }
        assertThrows(UnsupportedOperationException::class.java) { file.getOwner() }
        assertThrows(UnsupportedOperationException::class.java) {
            file.setMode(setOf(PosixFileModeBit.OWNER_READ))
        }
        assertThrows(UnsupportedOperationException::class.java) {
            file.restoreSeLinuxContext()
        }
        assertThrows(UnsupportedOperationException::class.java) {
            file.setSeLinuxContext("context".toByteString())
        }
    }
}
