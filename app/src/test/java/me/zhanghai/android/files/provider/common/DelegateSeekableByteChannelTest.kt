/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.io.File
import java.nio.ByteBuffer
import java8.nio.file.StandardOpenOption
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DelegateSeekableByteChannelTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun delegateForwardsPositionReadWriteSizeTruncateCloseAndForce() {
        val path = JvmTestFileSystems.path(folder.newFile("channel.bin"))
        val underlying = path.newByteChannel(StandardOpenOption.READ, StandardOpenOption.WRITE)
        val channel = DelegateSeekableByteChannel(underlying)
        assertTrue(channel is ForceableChannel)
        assertSame(channel, channel.position(0))
        assertEquals(3, channel.write(ByteBuffer.wrap(byteArrayOf(1, 2, 3))))
        assertEquals(3, channel.size())
        channel.position(1)
        val byte = ByteBuffer.allocate(1)
        assertEquals(1, channel.read(byte))
        assertEquals(2.toByte(), byte.array()[0])
        assertSame(channel, channel.truncate(2))
        assertEquals(2, channel.size())
        (channel as ForceableChannel).force(true)
        channel.close()
        assertFalse(channel.isOpen)
    }
}
