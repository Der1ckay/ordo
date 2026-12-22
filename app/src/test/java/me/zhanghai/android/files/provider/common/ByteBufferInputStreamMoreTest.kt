/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.InvalidMarkException
import org.junit.Assert.*
import org.junit.Test

class ByteBufferInputStreamMoreTest {
    @Test fun oversizedOrdinarySkipClampsToRemainingAndResetRequiresAMark() {
        val stream = ByteBufferInputStream(ByteBuffer.wrap(byteArrayOf(1, 2, 3)))
        assertThrows(InvalidMarkException::class.java) { stream.reset() }
        assertEquals(3, stream.skip(100))
        assertEquals(0, stream.available())
        assertEquals(-1, stream.read(ByteArray(1), 0, 1))
    }

    @Test fun everyStatefulOperationChecksForClosedStream() {
        val stream = ByteBufferInputStream(ByteBuffer.wrap(byteArrayOf(1)))
        stream.close()
        stream.close()

        assertThrows(IOException::class.java) { stream.read() }
        assertThrows(IOException::class.java) { stream.read(ByteArray(1), 0, 1) }
        assertThrows(IOException::class.java) { stream.skip(1) }
        assertThrows(IOException::class.java) { stream.available() }
        assertThrows(IOException::class.java) { stream.mark(1) }
        assertThrows(IOException::class.java) { stream.reset() }
    }

    @Test fun skipLongMaxValueClampsToRemainingBytes() {
        val stream = ByteBufferInputStream(ByteBuffer.wrap(byteArrayOf(1, 2, 3)))
        assertEquals(3L, stream.skip(Long.MAX_VALUE))
        assertEquals(-1, stream.read())
    }
}
