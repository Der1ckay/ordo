/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.archive.archiver

import java.io.IOException
import java.nio.ByteBuffer
import java8.nio.channels.SeekableByteChannel
import me.zhanghai.android.files.provider.common.PosixFileType

/** An entry for [FakeLibArchive.encode]; regular files get 0644, everything else 0755. */
internal fun fakeEntry(
    name: String?,
    type: PosixFileType = PosixFileType.REGULAR_FILE,
    data: ByteArray = ByteArray(0),
    configure: FakeLibArchive.Entry.() -> Unit = {}
): FakeLibArchive.Entry =
    FakeLibArchive.Entry().apply {
        pathname = name?.toByteArray()
        filetype = type.mode
        perm = if (type == PosixFileType.REGULAR_FILE) 420 else 493
        size = data.size.toLong()
        this.data = data
        configure()
    }

internal fun fakeArchive(vararg entries: FakeLibArchive.Entry): ByteArray =
    FakeLibArchive.encode(entries.toList())

/**
 * A growable in-memory channel that is not a ForceableChannel, i.e. the plain kind of channel a
 * provider without fsync hands out. [failWith] makes every read and position change throw.
 */
internal class BytesChannel(var bytes: ByteArray = ByteArray(0)) : SeekableByteChannel {
    private var position = 0L
    var failWith: IOException? = null
    var isClosed = false
        private set

    override fun read(dst: ByteBuffer): Int {
        failWith?.let { throw it }
        if (position >= bytes.size) {
            return -1
        }
        val length = minOf(dst.remaining(), bytes.size - position.toInt())
        dst.put(bytes, position.toInt(), length)
        position += length
        return length
    }

    override fun write(src: ByteBuffer): Int {
        val length = src.remaining()
        val end = position.toInt() + length
        if (end > bytes.size) {
            bytes = bytes.copyOf(end)
        }
        src.get(bytes, position.toInt(), length)
        position = end.toLong()
        return length
    }

    override fun position(): Long {
        failWith?.let { throw it }
        return position
    }

    override fun position(newPosition: Long): SeekableByteChannel {
        failWith?.let { throw it }
        position = newPosition
        return this
    }

    override fun size(): Long {
        return bytes.size.toLong()
    }

    override fun truncate(size: Long): SeekableByteChannel = throw UnsupportedOperationException()

    override fun isOpen(): Boolean = !isClosed

    override fun close() {
        isClosed = true
    }
}
