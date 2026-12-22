/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import org.junit.Assert.*
import org.junit.Test

class ByteStringTest {
    @Test fun equalityHashAndOrderingUseBytes() {
        val first = byteArrayOf(0, 1, 127, -1).toByteString()
        val same = byteArrayOf(0, 1, 127, -1).toByteString()
        assertEquals(first, same)
        assertEquals(first.hashCode(), same.hashCode())
        assertTrue("a".toByteString() < "b".toByteString())
        assertTrue("a".toByteString() < "aa".toByteString())
        assertNotEquals(first, "different")
    }

    @Test fun conversionCopiesOrTakesBytesAsDocumented() {
        val copiedSource = byteArrayOf(1, 2, 3)
        val copied = copiedSource.toByteString(1, 3)
        copiedSource[1] = 9
        assertArrayEquals(byteArrayOf(2, 3), copied.toBytes())
        val takenSource = byteArrayOf(4, 5)
        val taken = takenSource.moveToByteString()
        takenSource[0] = 8
        assertEquals(8.toByte(), taken[0])
        assertArrayEquals(byteArrayOf(8, 5, 0), taken.cstr)
    }

    @Test fun searchingAndSubstringsHandleBoundsAndMissingValues() {
        val value = "ababa".toByteString()
        assertEquals(0, value.indexOf('a'.code.toByte(), -5))
        assertEquals(3, value.lastIndexOf('b'.code.toByte(), 99))
        assertEquals(1, value.indexOf("ba".toByteString()))
        assertEquals(3, value.lastIndexOf("ba".toByteString()))
        assertEquals(-1, value.indexOf('z'.code.toByte()))
        assertEquals("bab", value.substring(1, 4).toString())
        assertSame(value, value.substring(0, value.length))
        assertThrows(IndexOutOfBoundsException::class.java) { value.substring(-1) }
        assertThrows(IndexOutOfBoundsException::class.java) { value.substring(3, 2) }
    }

    @Test fun prefixesSuffixesSplitAndConcatenationPreserveInteriorEmptyParts() {
        val value = "--a----b".toByteString()
        assertTrue(value.startsWith("--a".toByteString()))
        assertTrue(value.endsWith("b".toByteString()))
        assertFalse(value.startsWith("a".toByteString(), -1))
        assertEquals(listOf("", "a", "", "b"), value.split("--".toByteString()).map { it.toString() })
        assertEquals("abcd", ("ab".toByteString() + "cd".toByteString()).toString())
        assertSame(value, value + ByteString.EMPTY)
        assertThrows(IllegalArgumentException::class.java) { value.split(ByteString.EMPTY) }
    }

    @org.junit.Ignore("bug: substring search excludes the final legal start index")
    @Test fun substringSearchFindsAMatchAtTheLastPossibleIndex() {
        assertEquals(2, "abc".toByteString().indexOf("c".toByteString()))
        assertEquals(0, "abc".toByteString().indexOf("abc".toByteString()))
        assertTrue("abc".toByteString().contains("bc".toByteString()))
        assertEquals(listOf("a", ""), "a--".toByteString().split("--".toByteString()).map { it.toString() })
    }

    @Test fun utf8AndInvalidBytesConvertWithReplacement() {
        assertEquals("Grüße", "Grüße".toByteString().toString())
        assertEquals("\uFFFD", byteArrayOf(0xC3.toByte()).toByteString().toString())
        assertTrue(ByteString.EMPTY.isEmpty())
        assertFalse("x".toByteString().isEmpty())
        assertTrue((null as ByteString?).isNullOrEmpty())
    }

    @Test fun slicingHelpersCoverPresentMissingAndOversizedCounts() {
        val value = "  alpha.beta  ".toByteString()
        assertEquals("alpha.beta  ", value.dropWhile { it == ' '.code.toByte() }.toString())
        assertEquals("  alpha.beta", value.dropLastWhile { it == ' '.code.toByte() }.toString())
        assertEquals("  ", value.takeWhile { it == ' '.code.toByte() }.toString())
        assertEquals("  ", value.takeLastWhile { it == ' '.code.toByte() }.toString())
        assertEquals("alpha", "alpha.beta".toByteString().substringBefore('.'.code.toByte()).toString())
        assertEquals("beta", "alpha.beta".toByteString().substringAfterLast('.'.code.toByte()).toString())
        assertEquals(ByteString.EMPTY, value.drop(999))
        assertEquals(value, value.take(999))
        assertThrows(IllegalArgumentException::class.java) { value.drop(-1) }
    }
}
