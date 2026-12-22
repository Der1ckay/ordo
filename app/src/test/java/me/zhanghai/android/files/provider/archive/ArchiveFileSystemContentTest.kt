/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.archive

import io.mockk.every
import io.mockk.mockk
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.time.Instant
import java8.nio.file.AccessDeniedException
import java8.nio.file.AccessMode
import java8.nio.file.ClosedFileSystemException
import java8.nio.file.FileSystem
import java8.nio.file.FileSystemException
import java8.nio.file.NoSuchFileException
import java8.nio.file.NotDirectoryException
import java8.nio.file.NotLinkException
import java8.nio.file.OpenOption
import java8.nio.file.Path
import java8.nio.file.attribute.BasicFileAttributes
import java8.nio.file.attribute.FileTime
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.provider.archive.archiver.BytesChannel
import me.zhanghai.android.files.provider.archive.archiver.FakeLibArchive
import me.zhanghai.android.files.provider.archive.archiver.ShadowArchive
import me.zhanghai.android.files.provider.archive.archiver.ShadowArchiveEntry
import me.zhanghai.android.files.provider.archive.archiver.fakeArchive
import me.zhanghai.android.files.provider.archive.archiver.fakeEntry
import me.zhanghai.android.files.provider.common.ByteStringPath
import me.zhanghai.android.files.provider.common.IsDirectoryException
import me.zhanghai.android.files.provider.common.JvmTestFileSystems
import me.zhanghai.android.files.provider.common.PosixFileAttributeView
import me.zhanghai.android.files.provider.common.PosixFileType
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.libarchive.ArchiveException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * An archive opened as a file system, with libarchive replaced by [FakeLibArchive]: listing, reading, attributes,
 * links, passwords, refresh, damaged archives and the guards against entries that try to leave the archive root.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    shadows = [ShadowArchive::class, ShadowArchiveEntry::class],
    instrumentedPackages = ["me.zhanghai.android.libarchive"]
)
class ArchiveFileSystemContentTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val provider = ArchiveFileSystemProvider
    private val openFileSystems = mutableListOf<ArchiveFileSystem>()
    private val modified = FileTime.from(Instant.ofEpochSecond(1_650_000_000))

    @Before
    fun setUp() {
        useRobolectricApplication()
        FakeLibArchive.reset()
    }

    @After
    fun tearDown() {
        openFileSystems.forEach { it.close() }
        Settings.ARCHIVE_FILE_NAME_ENCODING.putValue("UTF-8")
    }

    @Test
    fun listsFoldersAndReadsFiles() {
        val root = open(
            fakeEntry("docs/readme.txt", data = "read me".toByteArray()) {
                mtimeSet = true
                mtimeSec = modified.toInstant().epochSecond
            },
            fakeEntry("empty", PosixFileType.DIRECTORY),
            fakeEntry("top.txt", data = "top".toByteArray())
        )

        assertEquals(setOf("/docs", "/empty", "/top.txt"), list(root))
        assertEquals(setOf("/docs/readme.txt"), list(root.resolve("docs")))
        assertEquals(emptySet<String>(), list(root.resolve("empty")))
        val readme = root.resolve("docs/readme.txt")
        assertEquals("read me", provider.newInputStream(readme).use { it.readBytes() }.decodeToString())
        provider.newInputStream(readme).use { stream ->
            assertEquals('r'.code, stream.read())
            assertEquals(2L, stream.skip(2))
            val buffer = ByteArray(10)
            assertEquals(4, stream.read(buffer))
            assertEquals("d me", buffer.decodeToString(0, 4))
            assertEquals(0, stream.available())
            assertThrows(IOException::class.java) { stream.reset() }
        }

        val attributes = provider.readAttributes(readme, BasicFileAttributes::class.java)
        assertTrue(attributes.isRegularFile)
        assertEquals(7L, attributes.size())
        assertEquals(modified, attributes.lastModifiedTime())
        val archiveAttributes = attributes as ArchiveFileAttributes
        assertEquals("docs/readme.txt", archiveAttributes.entryName())
        assertFalse(archiveAttributes.isEncrypted())
        // "docs" has no entry of its own, so it gets a synthesized folder with no time.
        val docs = provider.getFileAttributeView(root.resolve("docs"), PosixFileAttributeView::class.java)!!
            .readAttributes()
        assertTrue(docs.isDirectory)
        assertEquals(FileTime.fromMillis(0), docs.lastModifiedTime())

        provider.checkAccess(readme, AccessMode.READ)
        assertThrows(AccessDeniedException::class.java) { provider.checkAccess(readme, AccessMode.WRITE) }
        assertThrows(AccessDeniedException::class.java) { provider.checkAccess(readme, AccessMode.EXECUTE) }
        assertThrows(NoSuchFileException::class.java) { provider.checkAccess(root.resolve("missing")) }
    }

    @Test
    fun wrongKindsOfEntryAreRejected() {
        val root = open(
            fakeEntry("dir", PosixFileType.DIRECTORY),
            fakeEntry("file", data = "x".toByteArray()),
            fakeEntry("link", PosixFileType.SYMBOLIC_LINK) { symlink = "file".toByteArray() },
            fakeEntry("dangling", PosixFileType.SYMBOLIC_LINK)
        )

        assertThrows(IsDirectoryException::class.java) { provider.newInputStream(root.resolve("dir")) }
        assertThrows(NotDirectoryException::class.java) {
            provider.newDirectoryStream(root.resolve("file")) { true }
        }
        assertThrows(NotLinkException::class.java) { provider.readSymbolicLink(root.resolve("file")) }
        assertEquals("file", (provider.readSymbolicLink(root.resolve("link")) as ByteStringPath).toString())
        assertEquals("", (provider.readSymbolicLink(root.resolve("dangling")) as ByteStringPath).toString())
        assertThrows(NoSuchFileException::class.java) { provider.newInputStream(root.resolve("nothing")) }
    }

    @Test
    fun entriesCannotLeaveOrReplaceTheArchiveRoot() {
        val root = open(
            fakeEntry("/", PosixFileType.DIRECTORY) {
                mtimeSet = true
                mtimeSec = 42
            },
            fakeEntry("../../escape.txt", data = "e".toByteArray()),
            fakeEntry("/absolute.txt"),
            fakeEntry("folder/../..", PosixFileType.DIRECTORY),
            fakeEntry("./"),
            fakeEntry(""),
            fakeEntry("a/b/c/deep.txt"),
            fakeEntry("dup.txt", data = "first".toByteArray()),
            fakeEntry("dup.txt", data = "second".toByteArray())
        )

        assertEquals(setOf("/escape.txt", "/absolute.txt", "/a", "/dup.txt"), list(root))
        assertEquals(setOf("/a/b"), list(root.resolve("a")))
        assertEquals(setOf("/a/b/c/deep.txt"), list(root.resolve("a/b/c")))
        // The archive's own root folder entry is kept, a non-folder root is ignored.
        assertEquals(
            FileTime.from(Instant.ofEpochSecond(42)),
            provider.readAttributes(root, BasicFileAttributes::class.java).lastModifiedTime()
        )
        // The escaping entry is still readable, inside the archive.
        assertEquals("e", provider.newInputStream(root.resolve("escape.txt")).use { it.readBytes() }.decodeToString())
        assertEquals("first", provider.newInputStream(root.resolve("dup.txt")).use { it.readBytes() }.decodeToString())
    }

    @Test
    fun encryptedEntriesNeedTheRightPassword() {
        val root = open(fakeEntry("secret.txt", data = "classified".toByteArray()) { password = "pw" })
        val secret = root.resolve("secret.txt")
        assertTrue((provider.readAttributes(secret, BasicFileAttributes::class.java) as ArchiveFileAttributes)
            .isEncrypted())

        val missing = assertThrows(ArchivePasswordRequiredException::class.java) {
            provider.newInputStream(secret).use { it.read() }
        }
        assertEquals("Passphrase required for this entry", missing.reason)
        secret.archiveAddPassword("wrong")
        val wrong = assertThrows(ArchivePasswordRequiredException::class.java) {
            provider.newInputStream(secret).use { it.readBytes() }
        }
        assertTrue(wrong.cause is ArchiveException)
        secret.archiveAddPassword("pw")
        assertEquals("classified", provider.newInputStream(secret).use { it.readBytes() }.decodeToString())
    }

    @Test
    fun readFailuresAreMappedForEveryStreamCall() {
        val root = open(fakeEntry("f.txt", data = "abc".toByteArray()))
        val file = root.resolve("f.txt")
        provider.newInputStream(file).use { stream ->
            FakeLibArchive.nextReadDataFailure = ArchiveException(android.system.OsConstants.EINTR, "stop")
            assertThrows(InterruptedIOException::class.java) { stream.read() }
            FakeLibArchive.nextReadDataFailure = ArchiveException(-30, "broken")
            val broken = assertThrows(FileSystemException::class.java) { stream.read(ByteArray(2)) }
            assertEquals(file.toString(), broken.file)
            assertEquals("broken", broken.reason)
            FakeLibArchive.nextReadDataFailure = ArchiveException(-30, "broken")
            assertThrows(FileSystemException::class.java) { stream.read(ByteArray(2), 0, 2) }
            FakeLibArchive.nextReadDataFailure = ArchiveException(-30, "broken")
            assertThrows(FileSystemException::class.java) { stream.skip(1) }
        }
    }

    @Test
    fun refreshPicksUpAChangedArchive() {
        val archive = temporary.newFile("changing.fake")
        archive.writeBytes(fakeArchive(fakeEntry("old.txt", data = "old".toByteArray())))
        val root = openFile(archive)
        val old = root.resolve("old.txt")
        assertEquals(setOf("/old.txt"), list(root))

        archive.writeBytes(fakeArchive(fakeEntry("new.txt", data = "new".toByteArray())))
        // Until a refresh the cached listing is used, and the vanished entry cannot be opened.
        assertEquals(setOf("/old.txt"), list(root))
        assertThrows(NoSuchFileException::class.java) { provider.newInputStream(old) }
        old.archiveRefresh()
        assertEquals(setOf("/new.txt"), list(root))
        assertThrows(NoSuchFileException::class.java) { provider.checkAccess(old) }
        assertEquals(archive.path, old.archiveFile.toString())
    }

    @Test
    fun damagedArchivesFailAsFileSystemErrors() {
        val garbage = temporary.newFile("garbage.fake").apply { writeText("definitely not an archive") }
        val root = openFile(garbage)
        val damaged = assertThrows(FileSystemException::class.java) { list(root) }
        assertEquals("Unrecognized archive format", damaged.reason)

        FakeLibArchive.nextReadOpenFailure = ArchiveException(android.system.OsConstants.EINTR, "cancelled")
        assertThrows(InterruptedIOException::class.java) { list(root) }
        // Every archive opened along the way was freed again.
        assertEquals(2, FakeLibArchive.freedReads.size)
    }

    @Test
    fun closedFileSystemRefusesAccess() {
        val root = open(fakeEntry("f"))
        val fileSystem = root.fileSystem
        fileSystem.close()
        assertThrows(ClosedFileSystemException::class.java) { fileSystem.getEntry(root.resolve("f")) }
        assertThrows(ClosedFileSystemException::class.java) { list(root) }
    }

    @Test
    fun nonUtf8NamesUseTheConfiguredEncoding() {
        Settings.ARCHIVE_FILE_NAME_ENCODING.putValue("ISO-8859-1")
        val root = open(fakeEntry(null) { pathname = "café.txt".toByteArray(Charsets.ISO_8859_1) })
        assertEquals(setOf("/café.txt"), list(root))
    }

    @Test
    fun searchFindsMatchingEntries() {
        val root = open(fakeEntry("notes/todo.txt"), fakeEntry("notes/done.txt"), fakeEntry("other.bin"))
        val found = mutableListOf<Path>()
        provider.search(root, ".txt", 0) { found += it }
        assertEquals(setOf("/notes/todo.txt", "/notes/done.txt"), found.map { it.toString() }.toSet())
    }

    @Test
    fun archiveWithoutAChannelIsReadAsAStream() {
        val bytes = fakeArchive(fakeEntry("streamed.txt", data = "via stream".toByteArray()))
        val streams = mutableListOf<ByteArrayInputStream>()
        val archiveFile = mockPath {
            every { newByteChannel(any(), any<Set<OpenOption>>(), *anyVararg()) } throws
                UnsupportedOperationException("no seeking here")
            every { newInputStream(any(), *anyVararg()) } answers {
                ByteArrayInputStream(bytes).also { streams += it }
            }
        }
        val root = track(ArchiveFileSystem(provider, archiveFile)).rootDirectory

        assertEquals(setOf("/streamed.txt"), list(root))
        assertEquals(
            "via stream",
            provider.newInputStream(root.resolve("streamed.txt")).use { it.readBytes() }.decodeToString()
        )
        assertEquals(2, streams.size)
    }

    @Test
    fun channelWithoutForceIsUsedAndClosedOnFailure() {
        val channels = mutableListOf<BytesChannel>()
        var content = fakeArchive(fakeEntry("plain.txt", data = "plain".toByteArray()))
        val archiveFile = mockPath {
            every { newByteChannel(any(), any<Set<OpenOption>>(), *anyVararg()) } answers {
                BytesChannel(content).also { channels += it }
            }
        }
        val fileSystem = track(ArchiveFileSystem(provider, archiveFile))
        val root = fileSystem.rootDirectory

        assertEquals(setOf("/plain.txt"), list(root))
        assertEquals("plain", provider.newInputStream(root.resolve("plain.txt")).use { it.readBytes() }.decodeToString())
        assertTrue(channels.all { it.isClosed })

        content = "garbage".toByteArray()
        fileSystem.refresh()
        assertThrows(FileSystemException::class.java) { list(root) }
        assertTrue(channels.last().isClosed)
    }

    private fun open(vararg entries: FakeLibArchive.Entry): ArchivePath {
        val file = temporary.newFile()
        file.writeBytes(fakeArchive(*entries))
        return openFile(file)
    }

    private fun openFile(file: File): ArchivePath =
        track(ArchiveFileSystemProvider.getOrNewFileSystem(JvmTestFileSystems.path(file))).rootDirectory

    private fun track(fileSystem: ArchiveFileSystem): ArchiveFileSystem =
        fileSystem.also { openFileSystems += it }

    private fun list(directory: Path): Set<String> =
        provider.newDirectoryStream(directory) { true }.use { stream -> stream.map { it.toString() }.toSet() }

    private fun mockPath(stubs: FileSystemProvider.() -> Unit): Path {
        val fileProvider = mockk<FileSystemProvider>(block = stubs)
        val fileSystem = mockk<FileSystem> { every { provider() } returns fileProvider }
        return mockk { every { getFileSystem() } returns fileSystem }
    }
}
