/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.archive

import java8.nio.file.ClosedFileSystemException
import java8.nio.file.Paths
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.provider.common.toByteString
import me.zhanghai.android.files.provider.linux.LinuxFileSystemProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArchiveFileSystemTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun fixedFileSystemPropertiesDescribeAReadOnlyArchive() {
        val fileSystem = newFileSystem("properties.zip")
        try {
            assertSame(ArchiveFileSystemProvider, fileSystem.provider())
            assertEquals("/", fileSystem.separator)
            assertTrue(fileSystem.isReadOnly)
            assertTrue(fileSystem.isOpen)
            assertSame(fileSystem.rootDirectory, fileSystem.defaultDirectory)
            assertEquals(listOf(fileSystem.rootDirectory), fileSystem.rootDirectories.toList())
            assertEquals(setOf("basic", "posix", "archive"), fileSystem.supportedFileAttributeViews())
            fileSystem.addPassword("secret")
            fileSystem.refresh()
        } finally {
            fileSystem.close()
        }
    }

    @Test
    fun getPathJoinsAllSegmentsWithTheArchiveSeparator() {
        val fileSystem = newFileSystem("paths.zip")
        try {
            assertEquals("alpha/beta/gamma", fileSystem.getPath("alpha", "beta", "gamma").toString())
            assertEquals("/alpha/beta", fileSystem.getPath("/alpha", "beta").toString())
            assertEquals(
                "/bytes/path",
                fileSystem.getPath("/bytes".toByteString(), "path".toByteString()).toString()
            )
        } finally {
            fileSystem.close()
        }
    }

    @Test
    fun closeIsIdempotentAndClosedMutationChecksFail() {
        val archiveFile = Paths.get(temporary.newFile("close.zip").toURI())
        val fileSystem = ArchiveFileSystemProvider.getOrNewFileSystem(archiveFile)
        fileSystem.close()
        fileSystem.close()

        assertFalse(fileSystem.isOpen)
        assertThrows(ClosedFileSystemException::class.java) { fileSystem.addPassword("secret") }
        assertThrows(ClosedFileSystemException::class.java) { fileSystem.refresh() }
        val replacement = ArchiveFileSystemProvider.getOrNewFileSystem(archiveFile)
        try {
            assertTrue(replacement.isOpen)
            assertTrue(replacement !== fileSystem)
        } finally {
            replacement.close()
        }
    }

    @Test
    fun equalityAndHashCodeUseTheArchiveFile() {
        val archiveFile = Paths.get(temporary.newFile("equal.zip").toURI())
        val first = ArchiveFileSystem(ArchiveFileSystemProvider, archiveFile)
        val second = ArchiveFileSystem(ArchiveFileSystemProvider, archiveFile)
        val different = ArchiveFileSystem(
            ArchiveFileSystemProvider, Paths.get(temporary.newFile("different.zip").toURI())
        )
        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
        assertNotEquals(first, different)
        assertNotEquals(first, archiveFile)
    }

    @Test
    fun unsupportedServicesFailWithoutReadingTheArchive() {
        val fileSystem = newFileSystem("unsupported.zip")
        try {
            assertThrows(UnsupportedOperationException::class.java) { fileSystem.fileStores }
            assertThrows(UnsupportedOperationException::class.java) {
                fileSystem.getPathMatcher("glob:*.txt")
            }
            assertThrows(UnsupportedOperationException::class.java) {
                fileSystem.userPrincipalLookupService
            }
            assertThrows(UnsupportedOperationException::class.java) { fileSystem.newWatchService() }
        } finally {
            fileSystem.close()
        }
    }

    private fun newFileSystem(name: String): ArchiveFileSystem =
        ArchiveFileSystemProvider.getOrNewFileSystem(Paths.get(temporary.newFile(name).toURI()))

    companion object {
        @JvmStatic
        @BeforeClass
        fun installFileSystemProvider() {
            runCatching { FileSystemProvider.installDefaultProvider(LinuxFileSystemProvider) }
        }
    }
}
