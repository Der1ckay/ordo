/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.nio.ByteBuffer
import java8.nio.channels.SeekableByteChannel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DelegateSeekableByteChannelCoverageTest {
    private open class MemoryChannel : SeekableByteChannel {
        private var open = true
        override fun read(dst: ByteBuffer): Int = -1
        override fun write(src: ByteBuffer): Int = src.remaining().also { src.position(src.limit()) }
        override fun position(): Long = 0
        override fun position(newPosition: Long): SeekableByteChannel = this
        override fun size(): Long = 0
        override fun truncate(size: Long): SeekableByteChannel = this
        override fun isOpen(): Boolean = open
        override fun close() { open = false }
    }

    private class ForceableMemoryChannel : MemoryChannel(), ForceableChannel {
        override fun force(metaData: Boolean) = Unit
    }

    @Test fun factorySelectsNonForceableDelegateAndForwardsClose() {
        val source = MemoryChannel()
        val delegate = DelegateSeekableByteChannel(source)

        assertTrue(delegate is DelegateNonForceableSeekableByteChannel)
        delegate.close()
        assertFalse(source.isOpen)
    }

    @Test fun constructorsRejectTheWrongChannelCapability() {
        assertThrows(IllegalArgumentException::class.java) {
            DelegateNonForceableSeekableByteChannel(ForceableMemoryChannel())
        }
        assertThrows(IllegalArgumentException::class.java) {
            DelegateForceableSeekableByteChannel(MemoryChannel())
        }
    }
}
