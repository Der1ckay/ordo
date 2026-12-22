/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.io.IOException
import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class ByteBufferInputStreamTest {
    @Test fun readsUnsignedBytesArraysAndEndOfStream() {
        val stream = ByteBufferInputStream(ByteBuffer.wrap(byteArrayOf(0, 0xFF.toByte(), 2, 3)))
        assertEquals(0, stream.read())
        assertEquals(3, stream.available())
        val output = ByteArray(4) { 9 }
        assertEquals(2, stream.read(output, 1, 2))
        assertArrayEquals(byteArrayOf(9, 0xFF.toByte(), 2, 9), output)
        assertEquals(3, stream.read())
        assertEquals(-1, stream.read())
        assertEquals(0, stream.read(output, 0, 0))
    }

    @Test fun skipMarkResetAndCloseFollowInputStreamContract() {
        val stream = ByteBufferInputStream(ByteBuffer.wrap(byteArrayOf(1, 2, 3, 4)))
        assertEquals(0, stream.skip(-1))
        assertEquals(2, stream.skip(2))
        stream.mark(99)
        assertEquals(3, stream.read())
        stream.reset()
        assertEquals(3, stream.read())
        assertTrue(stream.markSupported())
        stream.close()
        assertThrows(IOException::class.java) { stream.available() }
    }

    @Test fun emptyByteBufferSingletonHasNoRemainingBytes() {
        assertSame(ByteBuffer::class.EMPTY, ByteBuffer::class.EMPTY)
        assertEquals(0, ByteBuffer::class.EMPTY.remaining())
    }
}
