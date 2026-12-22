/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.archive.archiver

import android.system.OsConstants
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.time.Instant
import java8.nio.charset.StandardCharsets
import java8.nio.file.attribute.FileTime
import me.zhanghai.android.files.provider.common.PosixFileMode
import me.zhanghai.android.files.provider.common.PosixFileType
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ReadArchive on top of [FakeLibArchive]: how libarchive's raw entry data becomes an [ReadArchive.Entry], how the
 * read/skip/seek callbacks drive the app's channel or stream, and that the native archive is freed exactly once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    shadows = [ShadowArchive::class, ShadowArchiveEntry::class],
    instrumentedPackages = ["me.zhanghai.android.libarchive"]
)
class ReadArchiveTest {
    @Before
    fun setUp() {
        FakeLibArchive.reset()
    }

    private val sample = fakeArchive(
        fakeEntry("docs/readme.txt", data = "hello archive".toByteArray()) {
            mtimeSet = true
            mtimeSec = 1_700_000_000
            mtimeNsec = 5
            atimeSet = true
            atimeSec = 1_700_000_100
            birthtimeSet = true
            birthtimeSec = 1_600_000_000
            birthtimeNsec = 7
            uid = 1000
            uname = "alice".toByteArray()
            gid = 2000
            gname = "staff".toByteArray()
        },
        fakeEntry("docs", PosixFileType.DIRECTORY),
        fakeEntry("docs/link", PosixFileType.SYMBOLIC_LINK) { symlink = "readme.txt".toByteArray() }
    )

    @Test
    fun channelArchiveTurnsLibarchiveEntriesIntoEntries() {
        ReadArchive(BytesChannel(sample), emptyList()).use { archive ->
            val file = archive.readEntry(StandardCharsets.UTF_8)!!
            assertEquals("docs/readme.txt", file.name)
            assertFalse(file.isEncrypted)
            assertEquals(PosixFileType.REGULAR_FILE, file.type)
            assertFalse(file.isDirectory)
            assertFalse(file.isSymbolicLink)
            assertEquals(13L, file.size)
            assertEquals(FileTime.from(Instant.ofEpochSecond(1_700_000_000, 5)), file.lastModifiedTime)
            assertEquals(FileTime.from(Instant.ofEpochSecond(1_700_000_100, 0)), file.lastAccessTime)
            assertEquals(FileTime.from(Instant.ofEpochSecond(1_600_000_000, 7)), file.creationTime)
            assertEquals(1000, file.owner!!.id)
            assertEquals("alice", file.owner!!.name)
            assertEquals(2000, file.group!!.id)
            assertEquals("staff", file.group!!.name)
            assertEquals(PosixFileMode.fromInt(420), file.mode)
            assertNull(file.symbolicLinkTarget)
            assertEquals("hello archive", archive.newDataInputStream().readBytes().decodeToString())

            val directory = archive.readEntry(StandardCharsets.UTF_8)!!
            assertTrue(directory.isDirectory)
            assertNull(directory.lastModifiedTime)
            assertNull(directory.lastAccessTime)
            assertNull(directory.creationTime)
            assertNull(directory.owner!!.name)

            val link = archive.readEntry(StandardCharsets.UTF_8)!!
            assertTrue(link.isSymbolicLink)
            assertEquals("readme.txt", link.symbolicLinkTarget)

            assertNull(archive.readEntry(StandardCharsets.UTF_8))
        }
        assertEquals(1, FakeLibArchive.freedReads.size)
    }

    @Test
    fun streamArchiveReadsTheSameEntries() {
        ReadArchive(ByteArrayInputStream(sample), listOf("first", "second")).use { archive ->
            assertEquals(listOf("first", "second"), FakeLibArchive.lastRead.passphrases)
            val names = generateSequence { archive.readEntry(StandardCharsets.UTF_8)?.name }.toList()
            assertEquals(listOf("docs/readme.txt", "docs", "docs/link"), names)
        }
    }

    @Test
    fun namesThatAreNotUtf8AreDecodedWithTheGivenCharset() {
        val latin1 = "café.txt".toByteArray(Charsets.ISO_8859_1)
        val bytes = fakeArchive(
            fakeEntry(null) {
                pathname = latin1
                uname = "jörg".toByteArray(Charsets.ISO_8859_1)
            }
        )
        ReadArchive(BytesChannel(bytes), emptyList()).use { archive ->
            val entry = archive.readEntry(Charsets.ISO_8859_1)!!
            assertEquals("café.txt", entry.name)
            assertEquals("jörg", entry.owner!!.name)
        }
    }

    @Test
    fun entryWithoutAnyNameIsRejected() {
        ReadArchive(BytesChannel(fakeArchive(fakeEntry(null))), emptyList()).use { archive ->
            val exception = assertThrows(ArchiveException::class.java) {
                archive.readEntry(StandardCharsets.UTF_8)
            }
            assertEquals(Archive.ERRNO_FATAL, exception.code)
        }
    }

    @Test
    fun dataStreamHonoursOffsetsAndSingleByteReads() {
        val bytes = fakeArchive(fakeEntry("f", data = byteArrayOf(1, 2, 3, 4, 5, 0xFF.toByte())))
        ReadArchive(BytesChannel(bytes), emptyList()).use { archive ->
            archive.readEntry(StandardCharsets.UTF_8)
            val stream = archive.newDataInputStream()
            assertEquals(1, stream.read())
            val buffer = ByteArray(6) { 9 }
            assertEquals(3, stream.read(buffer, 2, 3))
            assertArrayEquals(byteArrayOf(9, 9, 2, 3, 4, 9), buffer)
            assertEquals(5, stream.read())
            // Unsigned, so 0xFF is not mistaken for the end of the stream.
            assertEquals(0xFF, stream.read())
            assertEquals(-1, stream.read())
            assertEquals(-1, stream.read(buffer, 0, 6))
        }
    }

    @Test
    fun closeFreesOnceAndLaterReadsFail() {
        val archive = ReadArchive(BytesChannel(sample), emptyList())
        archive.readEntry(StandardCharsets.UTF_8)
        val stream = archive.newDataInputStream()
        archive.close()
        archive.close()

        assertEquals(1, FakeLibArchive.freedReads.size)
        val exception = assertThrows(IOException::class.java) { stream.read() }
        assertEquals("Archive is closed", exception.message)
    }

    @Test
    fun streamReadErrorsBecomeArchiveExceptionsAndFreeTheArchive() {
        val interrupted = assertThrows(ArchiveException::class.java) {
            ReadArchive(failingStream(InterruptedIOException()), emptyList())
        }
        assertEquals(OsConstants.EINTR, interrupted.code)
        assertTrue(interrupted.cause is InterruptedIOException)

        val failed = assertThrows(ArchiveException::class.java) {
            ReadArchive(failingStream(IOException("disk")), emptyList())
        }
        assertEquals(Archive.ERRNO_FATAL, failed.code)
        assertEquals("InputStream.read", failed.message)
        assertEquals(2, FakeLibArchive.freedReads.size)
    }

    @Test
    fun streamSkipErrorsBecomeArchiveExceptions() {
        val stream = object : InputStream() {
            var skipped = 0L
            override fun read(): Int = -1
            override fun skip(n: Long): Long {
                if (n > 100) throw IOException("too far")
                skipped += n
                return n
            }
        }
        // The stream is empty, so opening fails, but the skip callback stays reachable.
        assertThrows(ArchiveException::class.java) { ReadArchive(stream, emptyList()) }
        val skip = FakeLibArchive.lastRead.skipCallback
        assertEquals(7L, skip.onSkip(0, null, 7))
        assertEquals(7L, stream.skipped)
        val exception = assertThrows(ArchiveException::class.java) { skip.onSkip(0, null, 101) }
        assertEquals("InputStream.skip", exception.message)
    }

    @Test
    fun channelReadErrorsBecomeArchiveExceptionsAndFreeTheArchive() {
        val channel = BytesChannel(sample).apply { failWith = InterruptedIOException() }
        val exception = assertThrows(ArchiveException::class.java) {
            ReadArchive(channel, emptyList())
        }
        // The fake seeks first, so the channel fails on position() before any read.
        assertEquals(OsConstants.EINTR, exception.code)
        assertEquals("SeekableByteChannel.position", exception.message)
        assertEquals(1, FakeLibArchive.freedReads.size)
    }

    @Test
    fun channelCallbacksMoveThePositionAndRejectUnknownWhence() {
        val channel = BytesChannel(sample)
        ReadArchive(channel, emptyList()).use {
            val read = FakeLibArchive.lastRead
            channel.position(0)
            assertEquals(4L, read.skipCallback.onSkip(0, null, 4))
            assertEquals(4L, channel.position())
            assertEquals(6L, read.seekCallback.onSeek(0, null, 2, OsConstants.SEEK_CUR))
            assertEquals(sample.size - 1L, read.seekCallback.onSeek(0, null, -1, OsConstants.SEEK_END))
            assertEquals(3L, read.seekCallback.onSeek(0, null, 3, OsConstants.SEEK_SET))
            assertEquals(3L, channel.position())
            val unknown = assertThrows(ArchiveException::class.java) {
                read.seekCallback.onSeek(0, null, 0, 12345)
            }
            assertEquals(Archive.ERRNO_FATAL, unknown.code)

            channel.failWith = IOException("gone")
            val skipFailure = assertThrows(ArchiveException::class.java) {
                read.skipCallback.onSkip(0, null, 1)
            }
            assertEquals("SeekableByteChannel.position", skipFailure.message)
            val readFailure = assertThrows(ArchiveException::class.java) {
                read.readCallback.onRead(0, null)
            }
            assertEquals("SeekableByteChannel.read", readFailure.message)
            channel.failWith = null
        }
    }

    @Test
    fun unrecognizedDataFailsToOpenAndIsFreed() {
        assertThrows(ArchiveException::class.java) {
            ReadArchive(BytesChannel("not an archive".toByteArray()), emptyList())
        }
        assertEquals(1, FakeLibArchive.freedReads.size)
    }

    private fun failingStream(exception: IOException): InputStream =
        object : InputStream() {
            override fun read(): Int = throw exception
            override fun read(b: ByteArray, off: Int, len: Int): Int = throw exception
        }
}
