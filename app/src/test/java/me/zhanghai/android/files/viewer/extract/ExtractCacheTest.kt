/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.extract

import java.io.File
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ExtractCacheTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun copy_writesTheSameBytes() {
        val bytes = "ordo-extract".toByteArray()
        val target = File(folder.newFolder(), "out.bin")
        val seen = mutableListOf<Long>()
        val result = ExtractCache.copy(
            bytes.inputStream(), target, bytes.size.toLong(),
            spaceLeft = { 10_000L },
            onProgress = { copied, total ->
                seen += copied
                assertEquals(bytes.size.toLong(), total)
            },
            isCancelled = { false }
        )
        assertTrue(result is CopyResult.Done)
        assertEquals(bytes.size.toLong(), (result as CopyResult.Done).bytes)
        assertArrayEquals(bytes, target.readBytes())
        assertEquals(bytes.size.toLong(), seen.last())
    }

    @Test
    fun copy_cancelDropsThePartial() {
        val target = File(folder.newFolder(), "partial.bin")
        var reads = 0
        val input = object : InputStream() {
            private var left = 200_000
            override fun read(): Int = if (left-- > 0) 'a'.code else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (left <= 0) return -1
                val n = minOf(len, left)
                left -= n
                reads++
                return n
            }
        }
        val result = ExtractCache.copy(
            input, target, null,
            spaceLeft = { 50_000_000L },
            onProgress = { _, _ -> },
            isCancelled = { reads > 0 }
        )
        assertTrue(result is CopyResult.Cancelled)
        ExtractCopies.hold(target)
        try {
            assertFalse(ExtractCache.retain(result, target))
            assertFalse(target.exists())
        } finally {
            if (target.exists()) ExtractCopies.drop(target)
        }
    }

    @Test
    fun copy_knownSizeNeedsRoomBeforeAnyWrite() {
        val target = File(folder.newFolder(), "nospace.bin")
        val result = ExtractCache.copy(
            "abcdef".byteInputStream(), target, 100L,
            spaceLeft = { 50L },
            onProgress = { _, _ -> },
            isCancelled = { false }
        )
        assertTrue(result is CopyResult.NoSpace)
        assertFalse(target.exists())
    }

    @Test
    fun copy_unknownSizeAndNoFreeSpaceWritesNothing() {
        val target = File(folder.newFolder(), "zero.bin")
        val result = ExtractCache.copy(
            "hi".byteInputStream(), target, null,
            spaceLeft = { 0L },
            onProgress = { _, _ -> },
            isCancelled = { false }
        )
        assertTrue(result is CopyResult.NoSpace)
        assertFalse(target.exists())
    }

    @Test
    fun copy_unknownSizeRechecksAndStopsWhenSpaceRunsOut() {
        val target = File(folder.newFolder(), "mid.bin")
        val input = object : InputStream() {
            private var left = 3 * 1024 * 1024
            override fun read(): Int = if (left-- > 0) 1 else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (left <= 0) return -1
                val n = minOf(len, left)
                left -= n
                return n
            }
        }
        var checks = 0
        val result = ExtractCache.copy(
            input, target, null,
            spaceLeft = {
                checks++
                if (checks == 1) 50_000_000L else 0L
            },
            onProgress = { _, _ -> },
            isCancelled = { false }
        )
        assertTrue(result is CopyResult.NoSpace)
        assertFalse(ExtractCache.retain(result, target))
        assertFalse(target.exists())
    }

    @Test
    fun copy_readErrorWithNoRoomIsNoSpace() {
        var checks = 0
        val target = File(folder.newFolder(), "err.bin")
        val input = object : InputStream() {
            override fun read(): Int = throw IOException("closed")
            override fun read(b: ByteArray, off: Int, len: Int): Int = throw IOException("closed")
        }
        val result = ExtractCache.copy(
            input, target, null,
            spaceLeft = {
                if (checks++ == 0) 5_000_000L else 0L
            },
            onProgress = { _, _ -> },
            isCancelled = { false }
        )
        assertTrue(result is CopyResult.NoSpace)
    }

    @Test
    fun copy_closingTheStreamAfterCancelIsCancelled() {
        var cancel = false
        val target = File(folder.newFolder(), "cancel.bin")
        val input = object : InputStream() {
            override fun read(): Int = throw IOException("closed")
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                cancel = true
                throw IOException("closed")
            }
        }
        val result = ExtractCache.copy(
            input, target, 20L,
            spaceLeft = { 5_000_000L },
            onProgress = { _, _ -> },
            isCancelled = { cancel }
        )
        assertTrue(result is CopyResult.Cancelled)
    }

    @Test
    fun emptyCopyIsNotKept() {
        val target = File(folder.newFolder(), "empty.bin")
        val result = ExtractCache.copy(
            ByteArray(0).inputStream(), target, 0L,
            spaceLeft = { 1000L },
            onProgress = { _, _ -> },
            isCancelled = { false }
        )
        assertTrue(result is CopyResult.Done)
        assertEquals(0L, (result as CopyResult.Done).bytes)
        ExtractCopies.hold(target)
        try {
            assertFalse(ExtractCache.retain(result, target))
            assertFalse(target.exists())
        } finally {
            if (target.exists()) ExtractCopies.drop(target)
        }
    }

    @Test
    fun sessions_keepTheArchiveNameAndUseDifferentParents() {
        val first = ExtractCopies.create(folder.root, "photos.zip")
        val second = ExtractCopies.create(folder.root, "photos.zip")
        try {
            assertEquals("photos.zip", first.name)
            assertEquals(first.name, second.name)
            assertFalse(first.parentFile == second.parentFile)
            first.writeText("first")
            second.writeText("second")
            ExtractCopies.drop(first)
            assertFalse(first.parentFile!!.exists())
            assertEquals("second", second.readText())
        } finally {
            ExtractCopies.drop(first)
            ExtractCopies.drop(second)
        }
    }

    @Test
    fun deleteStale_usesAgeEvenWithoutOwnershipAfterProcessDeath() {
        val now = 2 * ExtractCopies.MAX_AGE_MILLIS
        val oldPartial = folder.newFolder("old-partial")
        File(oldPartial, "partial.zip").writeText("partial")
        val youngComplete = folder.newFolder("young-complete")
        File(youngComplete, "photos.zip").writeText("complete")
        val youngPartial = folder.newFolder("young-partial")
        val boundary = folder.newFolder("boundary")
        val future = folder.newFolder("future")
        assertTrue(oldPartial.setLastModified(now - ExtractCopies.MAX_AGE_MILLIS - 1))
        assertTrue(youngComplete.setLastModified(now - 1))
        assertTrue(youngPartial.setLastModified(now - 1))
        assertTrue(boundary.setLastModified(now - ExtractCopies.MAX_AGE_MILLIS))
        assertTrue(future.setLastModified(now + 1))
        ExtractCopies.deleteStale(folder.root, now)
        assertFalse(oldPartial.exists())
        assertTrue(youngComplete.exists())
        assertTrue(youngPartial.exists())
        assertTrue(boundary.exists())
        assertTrue(future.exists())
    }

    @Test
    fun deleteStale_registrationBetweenSweepStartAndListingProtectsSecondExtraction() {
        val now = 2 * ExtractCopies.MAX_AGE_MILLIS
        val first = ExtractCopies.create(folder.root, "first.zip")
        var second: File? = null
        val directory = object : File(folder.root.path) {
            override fun listFiles(): Array<File>? {
                // The old sweep snapshotted ownership before listing and deleted this second copy.
                second = ExtractCopies.create(folder.root, "second.zip").apply {
                    writeText("second copy")
                    assertTrue(parentFile!!.setLastModified(1L))
                }
                return super.listFiles()
            }
        }
        try {
            first.writeText("first copy")
            assertTrue(first.parentFile!!.setLastModified(1L))
            ExtractCopies.deleteStale(directory, now)
            assertEquals("first copy", first.readText())
            assertEquals("second copy", second!!.readText())
        } finally {
            ExtractCopies.drop(first)
            second?.let { ExtractCopies.drop(it) }
        }
    }

    @Test
    fun restore_requiresRecordedCompletionAndAnUnchangedReadableCopy() {
        val file = File(folder.newFolder(), "photos.zip")
        assertFalse(ExtractCache.isComplete(file, 8))
        file.writeText("complete")
        assertTrue(ExtractCache.isComplete(file, 8))
        assertFalse(ExtractCache.isComplete(file, -1))
        assertFalse(ExtractCache.isComplete(file, 0))
        assertFalse(ExtractCache.isComplete(file.parentFile!!, 8))
        file.writeText("short")
        assertFalse(ExtractCache.isComplete(file, 8))
        file.writeText("complete plus extra")
        assertFalse(ExtractCache.isComplete(file, 8))
        file.delete()
        assertFalse(ExtractCache.isComplete(file, 8))
    }

    @Test
    fun copy_doesNotAcceptEarlyEof() {
        val file = File(folder.newFolder(), "photos.zip")
        val result = ExtractCache.copy(
            "short".byteInputStream(), file, 10L,
            spaceLeft = { 10_000L }, onProgress = { _, _ -> }, isCancelled = { false }
        )
        assertTrue(result is CopyResult.Incomplete)
        assertFalse(ExtractCache.retain(result, file))
        assertFalse(file.parentFile!!.exists())
    }

    @Test
    fun copy_keepsTheDataWhenTheProviderReportsNoSizeOrTooSmallASize() {
        listOf(0L, 2L).forEach { reported ->
            val file = File(folder.newFolder(), "photos.zip")
            val result = ExtractCache.copy(
                "short".byteInputStream(), file, reported,
                spaceLeft = { 10_000L }, onProgress = { _, _ -> }, isCancelled = { false }
            )
            assertTrue(result is CopyResult.Done && result.bytes == 5L)
        }
    }

    @Test
    fun copy_cancelAtEofDoesNotPublishACompletedCopy() {
        var cancelled = false
        val file = File(folder.newFolder(), "photos.zip")
        val input = object : InputStream() {
            override fun read(): Int {
                cancelled = true
                return -1
            }
        }
        val result = ExtractCache.copy(
            input, file, null,
            spaceLeft = { 10_000L }, onProgress = { _, _ -> }, isCancelled = { cancelled }
        )
        assertTrue(result is CopyResult.Cancelled)
        assertFalse(ExtractCache.retain(result, file))
    }
}
