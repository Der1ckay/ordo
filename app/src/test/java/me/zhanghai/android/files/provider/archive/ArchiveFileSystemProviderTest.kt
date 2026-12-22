/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.archive

import java.net.URI
import java8.nio.file.FileSystemAlreadyExistsException
import java8.nio.file.FileSystemNotFoundException
import java8.nio.file.Path
import java8.nio.file.Paths
import java8.nio.file.ProviderMismatchException
import java8.nio.file.StandardOpenOption
import java8.nio.file.attribute.BasicFileAttributeView
import java8.nio.file.attribute.BasicFileAttributes
import java8.nio.file.attribute.FileAttribute
import java8.nio.file.attribute.FileAttributeView
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.provider.common.PosixFileAttributeView
import me.zhanghai.android.files.provider.common.ReadOnlyFileSystemException
import me.zhanghai.android.files.provider.linux.LinuxFileSystemProvider
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArchiveFileSystemProviderTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private lateinit var archiveFile: Path
    private lateinit var fileSystem: ArchiveFileSystem

    @Before
    fun setUp() {
        archiveFile = Paths.get(temporary.newFile("sample.zip").toURI())
        fileSystem = ArchiveFileSystemProvider.getOrNewFileSystem(archiveFile)
    }

    @After
    fun tearDown() {
        fileSystem.close()
    }

    @Test
    fun schemeAndCacheLifecycleMatchArchiveFile() {
        assertTrue(ArchiveFileSystemProvider.scheme == "archive")
        assertSame(fileSystem, ArchiveFileSystemProvider.getOrNewFileSystem(archiveFile))

        fileSystem.close()
        val replacement = ArchiveFileSystemProvider.getOrNewFileSystem(archiveFile)
        assertNotSame(fileSystem, replacement)
        fileSystem = replacement
    }

    @Test
    fun uriOperationsUseTheArchiveFileAndInnerPath() {
        val path = fileSystem.getPath("/folder/name with space.txt")
        val uri = path.toUri()

        assertTrue(uri.path.contains(archiveFile.toUri().toString()))
        assertTrue(uri.query.contains("folder/name with space.txt"))
        assertTrue(ArchiveFileSystemProvider.getPath(uri) == path)
        assertSame(fileSystem, ArchiveFileSystemProvider.getFileSystem(uri))
        assertThrows(FileSystemAlreadyExistsException::class.java) {
            ArchiveFileSystemProvider.newFileSystem(uri, emptyMap<String, Any>())
        }
    }

    @Test
    fun unknownAndMalformedUrisAreRejected() {
        val unknown = Paths.get(temporary.root.resolve("unknown.zip").toURI())
        val unknownUri = archiveUri(unknown, "/entry")
        assertThrows(FileSystemNotFoundException::class.java) {
            ArchiveFileSystemProvider.getFileSystem(unknownUri)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ArchiveFileSystemProvider.getPath(
                URI("wrong", "", "/${archiveFile.toUri()}", "/entry", null)
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            ArchiveFileSystemProvider.getPath(
                URI("archive", "", "/${archiveFile.toUri()}", null, null)
            )
        }
    }

    @Test
    fun mutatingOperationsRejectTheReadOnlyFileSystem() {
        val source = fileSystem.getPath("/source")
        val target = fileSystem.getPath("/target")

        assertThrows(ReadOnlyFileSystemException::class.java) {
            ArchiveFileSystemProvider.createDirectory(source)
        }
        assertThrows(ReadOnlyFileSystemException::class.java) {
            ArchiveFileSystemProvider.createSymbolicLink(source, target)
        }
        assertThrows(ReadOnlyFileSystemException::class.java) {
            ArchiveFileSystemProvider.createLink(source, target)
        }
        assertThrows(ReadOnlyFileSystemException::class.java) {
            ArchiveFileSystemProvider.delete(source)
        }
        assertThrows(ReadOnlyFileSystemException::class.java) {
            ArchiveFileSystemProvider.copy(source, target)
        }
        assertThrows(ReadOnlyFileSystemException::class.java) {
            ArchiveFileSystemProvider.move(source, target)
        }
        assertThrows(UnsupportedOperationException::class.java) {
            ArchiveFileSystemProvider.setAttribute(source, "basic:size", 1L)
        }
        assertThrows(UnsupportedOperationException::class.java) {
            ArchiveFileSystemProvider.newByteChannel(source, setOf(StandardOpenOption.WRITE))
        }
        assertThrows(UnsupportedOperationException::class.java) {
            ArchiveFileSystemProvider.newFileChannel(source, setOf(StandardOpenOption.READ))
        }
        assertThrows(UnsupportedOperationException::class.java) {
            ArchiveFileSystemProvider.newByteChannel(source, setOf(StandardOpenOption.READ))
        }
        val attribute = object : FileAttribute<String> {
            override fun name(): String = "test:value"

            override fun value(): String = "value"
        }
        assertThrows(UnsupportedOperationException::class.java) {
            ArchiveFileSystemProvider.newFileChannel(
                source, setOf(StandardOpenOption.READ), attribute
            )
        }
        assertThrows(UnsupportedOperationException::class.java) {
            ArchiveFileSystemProvider.newByteChannel(
                source, setOf(StandardOpenOption.READ), attribute
            )
        }
        assertThrows(UnsupportedOperationException::class.java) {
            ArchiveFileSystemProvider.readAttributes(source, UnsupportedAttributes::class.java)
        }
        assertThrows(UnsupportedOperationException::class.java) {
            ArchiveFileSystemProvider.readAttributes(source, "basic:*")
        }
    }

    @Test
    fun nonArchivePathsAreRejectedBeforeAnyIo() {
        val foreign = Paths.get(temporary.root.resolve("foreign").toURI())
        val archive = fileSystem.getPath("/entry")
        val filter = java8.nio.file.DirectoryStream.Filter<Path> { true }

        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.newInputStream(foreign)
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.newFileChannel(foreign, emptySet())
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.newByteChannel(foreign, emptySet())
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.newDirectoryStream(foreign, filter)
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.createDirectory(foreign)
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.createSymbolicLink(foreign, archive)
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.createSymbolicLink(archive, foreign)
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.createLink(foreign, archive)
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.createLink(archive, foreign)
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.delete(foreign)
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.readSymbolicLink(foreign)
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.copy(foreign, archive)
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.copy(archive, foreign)
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.move(foreign, archive)
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.move(archive, foreign)
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.isSameFile(foreign, archive)
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.isHidden(foreign)
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.getFileStore(foreign)
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.checkAccess(foreign)
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.getFileAttributeView(
                foreign, BasicFileAttributeView::class.java
            )
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.readAttributes(
                foreign, java8.nio.file.attribute.BasicFileAttributes::class.java
            )
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.readAttributes(foreign, "basic:*")
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.setAttribute(foreign, "basic:size", 1L)
        }
        assertThrows(ProviderMismatchException::class.java) {
            ArchiveFileSystemProvider.search(foreign, "x", 0) {}
        }
        assertThrows(UnsupportedOperationException::class.java) {
            ArchiveFileSystemProvider.observe(foreign, 0)
        }
    }

    @Test
    fun metadataChecksDoNotReadTheArchive() {
        val path = fileSystem.getPath("/same")
        assertTrue(ArchiveFileSystemProvider.isSameFile(path, path))
        assertFalse(ArchiveFileSystemProvider.isSameFile(path, archiveFile))
        assertFalse(ArchiveFileSystemProvider.isHidden(path))
        assertTrue(ArchiveFileSystemProvider.supportsFileAttributeView(ArchiveFileAttributeView::class.java))
        assertTrue(ArchiveFileSystemProvider.supportsFileAttributeView(BasicFileAttributeView::class.java))
        assertTrue(ArchiveFileSystemProvider.supportsFileAttributeView(PosixFileAttributeView::class.java))
        assertFalse(ArchiveFileSystemProvider.supportsFileAttributeView(UnsupportedView::class.java))
        assertTrue(
            ArchiveFileSystemProvider.getFileAttributeView(
                path, ArchiveFileAttributeView::class.java
            ) is ArchiveFileAttributeView
        )
        assertNull(ArchiveFileSystemProvider.getFileAttributeView(path, UnsupportedView::class.java))
    }

    private interface UnsupportedView : FileAttributeView

    private interface UnsupportedAttributes : BasicFileAttributes

    companion object {
        @JvmStatic
        @BeforeClass
        fun installFileSystemProvider() {
            runCatching { FileSystemProvider.installDefaultProvider(LinuxFileSystemProvider) }
        }

        private fun archiveUri(archiveFile: Path, innerPath: String): URI =
            URI("archive", "", "/${archiveFile.toUri()}", innerPath, null)
    }
}
