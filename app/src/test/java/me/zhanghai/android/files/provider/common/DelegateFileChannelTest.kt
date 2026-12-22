/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.MappedByteBuffer
import java.nio.channels.FileLock
import java.nio.channels.ReadableByteChannel
import java.nio.channels.WritableByteChannel
import java8.nio.channels.FileChannel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DelegateFileChannelTest {
    @get:Rule val folder = TemporaryFolder()

    private class HostFileChannel(private val channel: java.nio.channels.FileChannel) : FileChannel() {
        override fun read(dst: ByteBuffer) = channel.read(dst)
        override fun read(dsts: Array<ByteBuffer>, offset: Int, length: Int) = channel.read(dsts, offset, length)
        override fun write(src: ByteBuffer) = channel.write(src)
        override fun write(srcs: Array<ByteBuffer>, offset: Int, length: Int) = channel.write(srcs, offset, length)
        override fun position() = channel.position()
        override fun position(newPosition: Long): FileChannel = apply { channel.position(newPosition) }
        override fun size() = channel.size()
        override fun truncate(size: Long): FileChannel = apply { channel.truncate(size) }
        override fun force(metaData: Boolean) = channel.force(metaData)
        override fun transferTo(position: Long, count: Long, target: WritableByteChannel) =
            channel.transferTo(position, count, target)
        override fun transferFrom(src: ReadableByteChannel, position: Long, count: Long) =
            channel.transferFrom(src, position, count)
        override fun read(dst: ByteBuffer, position: Long) = channel.read(dst, position)
        override fun write(src: ByteBuffer, position: Long) = channel.write(src, position)
        override fun map(mode: MapMode, position: Long, size: Long): MappedByteBuffer =
            channel.map(mode, position, size)
        override fun lock(position: Long, size: Long, shared: Boolean): FileLock =
            channel.lock(position, size, shared)
        override fun tryLock(position: Long, size: Long, shared: Boolean): FileLock? =
            channel.tryLock(position, size, shared)
        override fun implCloseChannel() = channel.close()
    }

    @Test fun delegateForwardsSequentialPositionalAndSizingOperations() {
        val randomAccess = RandomAccessFile(folder.newFile("file.bin"), "rw")
        val channel = DelegateFileChannel(HostFileChannel(randomAccess.channel))
        assertSame(channel, channel.position(0))
        assertEquals(3, channel.write(ByteBuffer.wrap(byteArrayOf(1, 2, 3))))
        assertEquals(3L, channel.size())
        assertEquals(1, channel.write(ByteBuffer.wrap(byteArrayOf(9)), 1))
        val positional = ByteBuffer.allocate(1)
        assertEquals(1, channel.read(positional, 1))
        assertEquals(9, positional.array()[0].toInt())
        channel.position(0)
        val first = ByteBuffer.allocate(1)
        val rest = ByteBuffer.allocate(2)
        assertEquals(3L, channel.read(arrayOf(first, rest), 0, 2))
        assertArrayEquals(byteArrayOf(1), first.array())
        assertArrayEquals(byteArrayOf(9, 3), rest.array())
        assertSame(channel, channel.truncate(2))
        channel.force(true)
        assertEquals(2L, channel.size())
        channel.close()
        assertFalse(channel.isOpen)
    }

    @Test fun delegateForwardsMappingAndLocking() {
        val randomAccess = RandomAccessFile(folder.newFile("mapped.bin"), "rw")
        randomAccess.setLength(4)
        val channel = DelegateFileChannel(HostFileChannel(randomAccess.channel))
        channel.map(java.nio.channels.FileChannel.MapMode.READ_WRITE, 0, 4).put(0, 7.toByte())
        val lock = channel.lock(0, 1, false)
        assertTrue(lock.isValid)
        lock.release()
        val tryLock = channel.tryLock(1, 1, false)!!
        assertTrue(tryLock.isValid)
        tryLock.release()
        channel.close()
        assertEquals(7, RandomAccessFile(folder.root.resolve("mapped.bin"), "r").use { it.read() })
    }
}
