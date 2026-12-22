/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.MappedByteBuffer
import java.nio.channels.Channels
import java.nio.channels.FileLock
import java.nio.channels.ReadableByteChannel
import java.nio.channels.WritableByteChannel
import java8.nio.channels.FileChannel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DelegateFileChannelMoreTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun gatheringWriteAndTransfersAreForwarded() {
        val file = folder.newFile("transfer.bin")
        val channel = DelegateFileChannel(
            HostFileChannel(RandomAccessFile(file, "rw").channel)
        )
        val buffers = arrayOf(
            ByteBuffer.wrap("ab".toByteArray()), ByteBuffer.wrap("cd".toByteArray())
        )
        assertEquals(4L, channel.write(buffers, 0, buffers.size))

        val output = ByteArrayOutputStream()
        assertEquals(4L, channel.transferTo(0, 4, Channels.newChannel(output)))
        assertEquals("abcd", output.toString(Charsets.UTF_8.name()))

        val input = Channels.newChannel(ByteArrayInputStream("XY".toByteArray()))
        assertEquals(2L, channel.transferFrom(input, 1, 2))
        channel.close()
        assertEquals("aXYd", file.readText())
    }

    private class HostFileChannel(
        private val channel: java.nio.channels.FileChannel
    ) : FileChannel() {
        override fun read(dst: ByteBuffer) = channel.read(dst)
        override fun read(dsts: Array<ByteBuffer>, offset: Int, length: Int) =
            channel.read(dsts, offset, length)
        override fun write(src: ByteBuffer) = channel.write(src)
        override fun write(srcs: Array<ByteBuffer>, offset: Int, length: Int) =
            channel.write(srcs, offset, length)
        override fun position() = channel.position()
        override fun position(newPosition: Long): FileChannel = apply {
            channel.position(newPosition)
        }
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
}
