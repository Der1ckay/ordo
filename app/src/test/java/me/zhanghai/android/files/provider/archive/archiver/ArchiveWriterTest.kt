/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.archive.archiver

import java.io.ByteArrayInputStream
import java.time.Instant
import java8.nio.charset.StandardCharsets
import java8.nio.file.attribute.FileTime
import me.zhanghai.android.files.provider.common.JvmTestFileSystems
import me.zhanghai.android.files.provider.common.PosixFileMode
import me.zhanghai.android.files.provider.common.PosixFileModeBit
import me.zhanghai.android.files.provider.common.PosixFileType
import me.zhanghai.android.files.provider.common.PosixGroup
import me.zhanghai.android.files.provider.common.PosixUser
import me.zhanghai.android.files.provider.common.toByteString
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
 * ArchiveWriter and WriteArchive on top of [FakeLibArchive]: what ends up in the archive for files, folders, links,
 * vault streams and backup markers, and how a password is handed to libarchive. Everything written is read back
 * through ReadArchive, so both directions have to agree.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    shadows = [ShadowArchive::class, ShadowArchiveEntry::class],
    instrumentedPackages = ["me.zhanghai.android.libarchive"]
)
class ArchiveWriterTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Before
    fun setUp() {
        FakeLibArchive.reset()
    }

    @Test
    fun filesFoldersAndLinksFromDiskAreStoredWithTheirContent() {
        val content = ByteArray(10_000) { (it % 251).toByte() }
        val file = temporary.newFile("big.bin").apply { writeBytes(content) }
        val folder = temporary.newFolder("folder")
        val link = java.io.File(temporary.root, "link")
        java.nio.file.Files.createSymbolicLink(link.toPath(), java.nio.file.Paths.get("big.bin"))
        val channel = BytesChannel()
        val progress = mutableListOf<Long>()

        ArchiveWriter(channel, Archive.FORMAT_ZIP, Archive.FILTER_NONE, null).use { writer ->
            writer.write(path(file), JvmTestFileSystems.path("out/big.bin"), 0) { progress += it }
            writer.write(path(folder), JvmTestFileSystems.path("out/folder"), 0) { progress += it }
            writer.write(path(link), JvmTestFileSystems.path("out/link"), 0, null)
        }

        assertEquals(Archive.FORMAT_ZIP, FakeLibArchive.lastWrite.format)
        assertEquals(Archive.FILTER_NONE, FakeLibArchive.lastWrite.filter)
        assertEquals(1, FakeLibArchive.freedWrites)
        // Every entry handle was freed after its header was written.
        assertTrue(FakeLibArchive.entries.isEmpty())
        // Files report copied bytes, folders their attribute size once.
        assertEquals(content.size.toLong() + folder.length(), progress.sum())

        val entries = readBack(channel.bytes)
        assertEquals(listOf("out/big.bin", "out/folder", "out/link"), entries.map { it.first.name })
        val (bigEntry, bigData) = entries[0]
        assertEquals(PosixFileType.REGULAR_FILE, bigEntry.type)
        assertEquals(content.size.toLong(), bigEntry.size)
        assertEquals(PosixFileMode.FILE_DEFAULT, bigEntry.mode)
        assertEquals(file.lastModified() / 1000, bigEntry.lastModifiedTime!!.toInstant().epochSecond)
        assertArrayEquals(content, bigData)
        assertEquals(PosixFileType.DIRECTORY, entries[1].first.type)
        assertEquals(PosixFileMode.DIRECTORY_DEFAULT, entries[1].first.mode)
        assertEquals(PosixFileType.SYMBOLIC_LINK, entries[2].first.type)
        assertEquals(PosixFileMode.SYMBOLIC_LINK_DEFAULT, entries[2].first.mode)
        assertEquals("big.bin", entries[2].first.symbolicLinkTarget)
        assertEquals(0, entries[2].second.size)
    }

    @Test
    fun vaultStreamsAndFolderMarkersAreStoredAsGiven() {
        val time = FileTime.from(Instant.ofEpochSecond(1_234_567_890, 42))
        val channel = BytesChannel()
        var reported = 0L

        ArchiveWriter(channel, Archive.FORMAT_TAR, Archive.FILTER_GZIP, null).use { writer ->
            writer.writeDirectory("backup/", time)
            writer.write(ByteArrayInputStream("secret".toByteArray()), "backup/note.txt", 6, time, 0) {
                reported += it
            }
        }

        assertEquals(6L, reported)
        assertEquals(Archive.FILTER_GZIP, FakeLibArchive.lastWrite.filter)
        val entries = readBack(channel.bytes)
        val (marker, markerData) = entries[0]
        assertEquals("backup/", marker.name)
        assertEquals(PosixFileType.DIRECTORY, marker.type)
        assertEquals(0L, marker.size)
        assertEquals(time, marker.lastModifiedTime)
        assertEquals(0, markerData.size)
        val (note, noteData) = entries[1]
        assertEquals(PosixFileType.REGULAR_FILE, note.type)
        assertEquals(PosixFileMode.FILE_DEFAULT, note.mode)
        assertEquals(time, note.lastModifiedTime)
        assertEquals("secret", noteData.decodeToString())
    }

    @Test
    fun entryCarriesAllTimesOwnershipModeAndLinkTarget() {
        val modified = FileTime.from(Instant.ofEpochSecond(100, 1))
        val accessed = FileTime.from(Instant.ofEpochSecond(200, 2))
        val created = FileTime.from(Instant.ofEpochSecond(300, 3))
        val mode = setOf(PosixFileModeBit.OWNER_READ, PosixFileModeBit.OWNER_EXECUTE)
        val channel = BytesChannel()

        WriteArchive(channel, Archive.FORMAT_TAR, Archive.FILTER_NONE, null).use { archive ->
            archive.Entry(
                "bin/tool", modified, accessed, created, PosixFileType.SYMBOLIC_LINK, 0,
                PosixUser(7, "seven".toByteString()), PosixGroup(8, "eight".toByteString()), mode,
                "../lib/tool"
            ).use { archive.writeEntry(it) }
            archive.Entry(
                "anonymous", null, null, null, PosixFileType.REGULAR_FILE, 0, PosixUser(9, null),
                PosixGroup(10, null), mode, null
            ).use { archive.writeEntry(it) }
        }

        val entries = readBack(channel.bytes).map { it.first }
        val tool = entries[0]
        assertEquals(modified, tool.lastModifiedTime)
        assertEquals(accessed, tool.lastAccessTime)
        assertEquals(created, tool.creationTime)
        assertEquals(7, tool.owner!!.id)
        assertEquals("seven", tool.owner!!.name)
        assertEquals(8, tool.group!!.id)
        assertEquals("eight", tool.group!!.name)
        assertEquals(mode, tool.mode)
        assertEquals("../lib/tool", tool.symbolicLinkTarget)
        val anonymous = entries[1]
        assertNull(anonymous.lastModifiedTime)
        assertEquals(9, anonymous.owner!!.id)
        assertNull(anonymous.owner!!.name)
        assertNull(anonymous.group!!.name)
    }

    @Test
    fun passwordEncryptsZipEntriesWithAes256() {
        val channel = BytesChannel()
        ArchiveWriter(channel, Archive.FORMAT_ZIP, Archive.FILTER_NONE, "hunter2").use { writer ->
            writer.write(
                ByteArrayInputStream("payload".toByteArray()), "locked.txt", 7,
                FileTime.fromMillis(0), 0, null
            )
        }
        assertEquals("hunter2", String(FakeLibArchive.lastWrite.passphrase))
        assertEquals(mapOf("encryption" to "aes256"), FakeLibArchive.lastWrite.formatOptions)

        fun readWith(passwords: List<String>): String =
            ReadArchive(BytesChannel(channel.bytes), passwords).use { archive ->
                val entry = archive.readEntry(StandardCharsets.UTF_8)!!
                assertTrue(entry.isEncrypted)
                archive.newDataInputStream().readBytes().decodeToString()
            }

        val missing = assertThrows(ArchiveException::class.java) { readWith(emptyList()) }
        assertEquals("Passphrase required for this entry", missing.message)
        val wrong = assertThrows(ArchiveException::class.java) { readWith(listOf("guess")) }
        assertEquals("Incorrect passphrase", wrong.message)
        assertEquals("payload", readWith(listOf("guess", "hunter2")))
    }

    @Test
    fun passwordForAnotherFormatIsRejectedAndTheArchiveFreed() {
        assertThrows(IllegalArgumentException::class.java) {
            WriteArchive(BytesChannel(), Archive.FORMAT_7ZIP, Archive.FILTER_NONE, "secret")
        }
        assertEquals(1, FakeLibArchive.freedWrites)
    }

    @Test
    fun singleByteWritesReachTheArchive() {
        val channel = BytesChannel()
        WriteArchive(channel, Archive.FORMAT_TAR, Archive.FILTER_NONE, null).use { archive ->
            archive.Entry(
                "one", null, null, null, PosixFileType.REGULAR_FILE, 1, null, null,
                PosixFileMode.FILE_DEFAULT, null
            ).use { archive.writeEntry(it) }
            archive.newDataOutputStream().write('x'.code)
        }
        assertEquals("x", readBack(channel.bytes).single().second.decodeToString())
    }

    private fun path(file: java.io.File) = JvmTestFileSystems.path(file)

    private fun readBack(bytes: ByteArray): List<Pair<ReadArchive.Entry, ByteArray>> {
        return ReadArchive(BytesChannel(bytes), emptyList()).use { archive ->
            generateSequence {
                archive.readEntry(StandardCharsets.UTF_8)?.let {
                    it to archive.newDataInputStream().readBytes()
                }
            }.toList()
        }
    }
}
