/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.ClosedChannelException
import java.nio.channels.NonReadableChannelException
import java.util.Random
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Future
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AbstractFileByteChannelTest {
    @get:Rule val folder = TemporaryFolder()

    private class RandomAccessChannel(file: java.io.File, append: Boolean = false) :
        AbstractFileByteChannel(append) {
        private val randomAccess = RandomAccessFile(file, "rw")

        override fun onReadAsync(position: Long, size: Int, timeoutMillis: Long): Future<ByteBuffer> =
            CompletableFuture.completedFuture(onRead(position, size))

        override fun onRead(position: Long, size: Int): ByteBuffer {
            val length = (randomAccess.length() - position).coerceAtLeast(0).coerceAtMost(size.toLong()).toInt()
            val bytes = ByteArray(length)
            randomAccess.seek(position)
            randomAccess.readFully(bytes)
            return ByteBuffer.wrap(bytes)
        }

        override fun onWrite(position: Long, source: ByteBuffer) {
            randomAccess.seek(position)
            val bytes = ByteArray(source.remaining())
            source.get(bytes)
            randomAccess.write(bytes)
        }

        override fun onTruncate(size: Long) = randomAccess.setLength(size)
        override fun onSize(): Long = randomAccess.length()
        override fun onForce(metaData: Boolean) = randomAccess.channel.force(metaData)
        override fun onClose() = randomAccess.close()
    }

    @Test fun randomDataRoundTripsAcrossInternalBufferBoundary() {
        val file = folder.newFile("large.bin")
        val bytes = ByteArray(1024 * 1024 + 257).also { Random(12345).nextBytes(it) }
        RandomAccessChannel(file).use { channel ->
            assertEquals(bytes.size, channel.write(ByteBuffer.wrap(bytes)))
            assertEquals(bytes.size.toLong(), channel.position())
            assertEquals(bytes.size.toLong(), channel.size())
            channel.position(0)
            val output = ByteBuffer.allocate(bytes.size)
            while (output.hasRemaining()) assertTrue(channel.read(output) > 0)
            assertEquals(-1, channel.read(ByteBuffer.allocate(1)))
            assertArrayEquals(bytes, output.array())
        }
    }

    @Test fun positionTruncateZeroLengthAndClosedChecksWork() {
        val channel = RandomAccessChannel(folder.newFile("positions.bin"))
        assertEquals(0, channel.write(ByteBuffer.allocate(0)))
        channel.write(ByteBuffer.wrap(byteArrayOf(1, 2, 3, 4)))
        assertSame(channel, channel.position(2))
        assertEquals(0, channel.read(ByteBuffer.allocate(0)))
        assertSame(channel, channel.truncate(3))
        assertEquals(3, channel.size())
        channel.force(true)
        channel.close()
        channel.close()
        assertFalse(channel.isOpen)
        assertThrows(ClosedChannelException::class.java) { channel.size() }
    }

    @Test fun appendWritesAtCurrentEndAndCannotReadOrReposition() {
        val file = folder.newFile("append.bin").apply { writeBytes(byteArrayOf(1, 2)) }
        RandomAccessChannel(file, append = true).use { channel ->
            assertEquals(2, channel.position())
            assertSame(channel, channel.position(0))
            channel.write(ByteBuffer.wrap(byteArrayOf(3, 4)))
            assertEquals(4, channel.position())
            assertThrows(NonReadableChannelException::class.java) { channel.read(ByteBuffer.allocate(1)) }
        }
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), file.readBytes())
    }
}
