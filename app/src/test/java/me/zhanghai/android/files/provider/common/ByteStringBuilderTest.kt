/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import org.junit.Assert.*
import org.junit.Test

class ByteStringBuilderTest {
    @Test fun appendGrowsPastInitialCapacityAndPreservesContent() {
        val builder = ByteStringBuilder(1)
        builder.append('a'.code.toByte()).append("bcdef".toByteArray(), 1, 5)
        assertEquals("acdef", builder.toString())
        assertEquals(5, builder.length)
        assertTrue(builder.capacity() >= 5)
        assertEquals('c'.code.toByte(), builder[1])
        assertThrows(IndexOutOfBoundsException::class.java) { builder[5] }
    }

    @Test fun byteStringConstructorAndConversionDoNotShareMutableStorage() {
        val builder = ByteStringBuilder("start".toByteString())
        val snapshot = builder.toByteString()
        builder.append('!'.code.toByte())
        assertEquals("start", snapshot.toString())
        assertEquals("start!", builder.toString())
        assertFalse(builder.isEmpty)
        assertTrue(ByteStringBuilder().isEmpty)
    }
}
