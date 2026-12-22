/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.channels.Channels
import org.junit.Assert.*
import org.junit.Test

class DelegateStreamsTest {
    @Test fun inputDelegateForwardsReadingSkippingMarkingAndAvailability() {
        val delegate = DelegateInputStream(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)))
        assertTrue(delegate.markSupported())
        delegate.mark(4)
        assertEquals(1, delegate.read())
        val bytes = ByteArray(2)
        assertEquals(2, delegate.read(bytes))
        assertArrayEquals(byteArrayOf(2, 3), bytes)
        delegate.reset()
        assertEquals(2, delegate.skip(2))
        assertEquals(2, delegate.available())
        delegate.close()
    }

    @Test fun outputDelegateForwardsEveryWriteFormAndFlush() {
        val output = ByteArrayOutputStream()
        DelegateOutputStream(output).use {
            it.write(1)
            it.write(byteArrayOf(2, 3))
            it.write(byteArrayOf(8, 4, 5, 9), 1, 2)
            it.flush()
        }
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5), output.toByteArray())
    }

    @Test fun channelAdaptersReadAndWriteUnderlyingChannels() {
        val input = byteArrayOf(5, 6, 7)
        val readable = Channels.newChannel(ByteArrayInputStream(input))
        assertArrayEquals(input, readable.newInputStream().readBytes())
        val output = ByteArrayOutputStream()
        val writable = Channels.newChannel(output)
        writable.newOutputStream().use { it.write(input) }
        assertArrayEquals(input, output.toByteArray())
    }
}
