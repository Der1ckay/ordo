/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class ByteBufferExtensionsTest {
    @Test fun emptyBufferIsSharedAndHasNoRemainingBytes() {
        assertSame(ByteBuffer::class.EMPTY, ByteBuffer::class.EMPTY)
        assertEquals(0, ByteBuffer::class.EMPTY.remaining())
    }

    @Test(timeout = 5000) fun consumeToArrayHandlesHeapDirectAndReadOnlyBuffers() {
        val heap = ByteBuffer.wrap(byteArrayOf(0, 1, 2, 3, 4), 1, 3)
        val (a, o) = heap.consumeToArray()
        assertEquals(listOf<Byte>(1, 2, 3), a.slice(o until o + 3))
        assertEquals(0, heap.remaining())
        val direct = ByteBuffer.allocateDirect(3).put(byteArrayOf(5, 6, 7)).flip() as ByteBuffer
        val (b, ob) = direct.consumeToArray()
        assertEquals(listOf<Byte>(5, 6, 7), b.slice(ob until ob + 3))
        assertEquals(0, direct.remaining())
        val ro = ByteBuffer.wrap(byteArrayOf(8, 9)).asReadOnlyBuffer()
        val (c, oc) = ro.consumeToArray()
        assertEquals(listOf<Byte>(8, 9), c.slice(oc until oc + 2))
        assertEquals(0, ro.remaining())
    }
}
