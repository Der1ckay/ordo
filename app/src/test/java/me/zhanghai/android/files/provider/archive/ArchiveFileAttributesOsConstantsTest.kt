/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.archive

import java.time.Instant
import java8.nio.file.Paths
import java8.nio.file.attribute.FileTime
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.provider.archive.archiver.ReadArchive
import me.zhanghai.android.files.provider.common.PosixFileModeBit
import me.zhanghai.android.files.provider.common.PosixFileType
import me.zhanghai.android.files.provider.common.PosixGroup
import me.zhanghai.android.files.provider.common.PosixUser
import me.zhanghai.android.files.provider.common.toByteString
import me.zhanghai.android.files.provider.linux.LinuxFileSystemProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArchiveFileAttributesOsConstantsTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun entryValuesAreExposedAsFileAttributes() {
        val archiveFile = Paths.get(temporary.newFile("attributes.zip").toURI())
        val modified = FileTime.from(Instant.ofEpochSecond(100, 2))
        val accessed = FileTime.from(Instant.ofEpochSecond(200, 3))
        val created = FileTime.from(Instant.ofEpochSecond(300, 4))
        val owner = PosixUser(42, "owner".toByteString())
        val group = PosixGroup(84, "group".toByteString())
        val mode = setOf(PosixFileModeBit.OWNER_READ, PosixFileModeBit.OWNER_WRITE)
        val entry = ReadArchive.Entry(
            "folder/file.txt", true, modified, accessed, created, PosixFileType.REGULAR_FILE,
            1234L, owner, group, mode, null
        )

        val attributes = ArchiveFileAttributes.from(archiveFile, entry)

        assertFalse(entry.isDirectory)
        assertFalse(entry.isSymbolicLink)
        assertEquals(modified, attributes.lastModifiedTime())
        assertEquals(accessed, attributes.lastAccessTime())
        assertEquals(created, attributes.creationTime())
        assertTrue(attributes.isRegularFile)
        assertFalse(attributes.isDirectory)
        assertFalse(attributes.isSymbolicLink)
        assertFalse(attributes.isOther)
        assertEquals(1234L, attributes.size())
        assertSame(owner, attributes.owner())
        assertSame(group, attributes.group())
        assertEquals(mode, attributes.mode())
        assertNull(attributes.seLinuxContext())
        assertTrue(attributes.isEncrypted())
        assertEquals("folder/file.txt", attributes.entryName())
        assertEquals(ArchiveFileKey(archiveFile, entry.name), attributes.fileKey())
    }

    @Test
    fun absentTimesFallBackToEpochAndModificationTime() {
        val archiveFile = Paths.get(temporary.newFile("fallback.zip").toURI())
        val entry = ReadArchive.Entry(
            "directory", false, null, null, null, PosixFileType.DIRECTORY, 0L, null, null,
            emptySet(), null
        )

        val attributes = ArchiveFileAttributes.from(archiveFile, entry)

        assertTrue(entry.isDirectory)
        assertFalse(entry.isSymbolicLink)
        val epoch = FileTime.fromMillis(0)
        assertEquals(epoch, attributes.lastModifiedTime())
        assertEquals(epoch, attributes.lastAccessTime())
        assertEquals(epoch, attributes.creationTime())
        assertTrue(attributes.isDirectory)
        assertFalse(attributes.isRegularFile)
        assertFalse(attributes.isEncrypted())
    }

    @Test
    fun accessAndCreationTimesIndependentlyFallBackToModificationTime() {
        val archiveFile = Paths.get(temporary.newFile("partial-times.zip").toURI())
        val modified = FileTime.fromMillis(9876)
        val entry = ReadArchive.Entry(
            "link", false, modified, null, null, PosixFileType.SYMBOLIC_LINK, 5L, null, null,
            emptySet(), "target"
        )

        val attributes = ArchiveFileAttributes.from(archiveFile, entry)

        assertFalse(entry.isDirectory)
        assertTrue(entry.isSymbolicLink)
        assertEquals(modified, attributes.lastAccessTime())
        assertEquals(modified, attributes.creationTime())
        assertTrue(attributes.isSymbolicLink)
    }

    @Test
    fun fileKeysUseBothArchiveAndEntryNameForEquality() {
        val archiveFile = Paths.get(temporary.newFile("keys.zip").toURI())
        val same = ArchiveFileKey(archiveFile, "entry")
        val equal = ArchiveFileKey(archiveFile, "entry")
        val otherEntry = ArchiveFileKey(archiveFile, "other")
        val otherArchive = ArchiveFileKey(
            Paths.get(temporary.newFile("other.zip").toURI()), "entry"
        )

        assertEquals(same, equal)
        assertEquals(same.hashCode(), equal.hashCode())
        assertTrue(same != otherEntry)
        assertTrue(same != otherArchive)
    }

    companion object {
        @JvmStatic
        @BeforeClass
        fun installFileSystemProvider() {
            runCatching { FileSystemProvider.installDefaultProvider(LinuxFileSystemProvider) }
        }
    }
}
