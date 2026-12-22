/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import org.junit.Assert.*
import org.junit.Test

class ByteStringMoreTest {
    @Test fun largeStringConversionIsCachedAndLosslesslyDecoded() {
        val text = "Grüße-".repeat(2_000)
        val value = ByteString.fromBytes(text.toByteArray())
        val first = value.toString()

        assertEquals(text, first)
        assertSame(first, value.toString())
        assertEquals(text.toByteArray().size, value.length)
    }

    @Test fun factoriesCopyRangesAndReturnedByteCopiesCannotMutateTheValue() {
        val source = byteArrayOf(9, 1, 2, 8)
        val value = ByteString.fromBytes(source, 1, 3)
        source[1] = 7
        val copy = value.toBytes()
        copy[0] = 6

        assertArrayEquals(byteArrayOf(1, 2), value.toBytes())
        assertThrows(IndexOutOfBoundsException::class.java) {
            ByteString.fromBytes(source, -1, 2)
        }
        assertEquals(0xFF.toByte(), 0xFF.toByte().toByteString()[0])
    }

    @Test fun comparisonUsesSignedBytesThenLengthAndHashIsStable() {
        val negative = byteArrayOf(0x80.toByte()).toByteString()
        val positive = byteArrayOf(0x7F).toByteString()
        val prefix = byteArrayOf(0x80.toByte(), 0).toByteString()

        assertTrue(negative < positive)
        assertTrue(negative < prefix)
        assertEquals(negative.hashCode(), negative.hashCode())
        assertEquals(negative, byteArrayOf(0x80.toByte()).toByteString())
    }

    @Test fun emptyPrefixesConcatenationAndSubstringBoundsFollowTheirContracts() {
        val value = "abc".toByteString()
        assertTrue(value.startsWith(ByteString.EMPTY, value.length))
        assertTrue(value.endsWith(ByteString.EMPTY))
        assertFalse(value.startsWith("abcd".toByteString()))
        assertEquals(value, ByteString.EMPTY + value)
        assertNotSame(value, ByteString.EMPTY + value)
        assertThrows(IndexOutOfBoundsException::class.java) { value.substring(0, 4) }
        assertThrows(IndexOutOfBoundsException::class.java) { value.substring(4, 4) }
        assertEquals(ByteString.EMPTY, value.substring(2..1))
    }

    @Test fun remainingSlicingAndDelimiterHelpersCoverPresentAndMissingBranches() {
        val value = "a.b.c".toByteString()
        val fallback = "fallback".toByteString()

        assertEquals("b.c", value.drop(2).toString())
        assertEquals("a.b", value.dropLast(2).toString())
        assertEquals("b.c", value.takeLast(3).toString())
        assertNull(ByteString.EMPTY.takeIfNotEmpty())
        assertSame(value, value.takeIfNotEmpty())
        assertFalse((value as ByteString?).isNullOrEmpty())
        assertEquals("a", value.substringBefore(".b".toByteString()).toString())
        assertEquals("c", value.substringAfter("b.".toByteString()).toString())
        assertEquals("a.b", value.substringBeforeLast('.'.code.toByte()).toString())
        assertEquals("a.b", value.substringBeforeLast(".c".toByteString()).toString())
        assertEquals("b.c", value.substringAfter('.'.code.toByte()).toString())
        assertEquals("c", value.substringAfterLast(".".toByteString()).toString())
        assertSame(fallback, value.substringBefore('x'.code.toByte(), fallback))
        assertSame(fallback, value.substringAfter("x".toByteString(), fallback))
        assertThrows(IllegalArgumentException::class.java) { value.takeLast(-1) }
        assertThrows(IllegalArgumentException::class.java) { value.dropLast(-1) }
    }
}
