/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.text

import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextEditorEncodingTest {
    @Test
    fun validTextIsNotLossy() {
        val (text, lossy) = decodeText("Grüße\n".toByteArray(), StandardCharsets.UTF_8)
        assertEquals("Grüße\n", text)
        assertFalse(lossy)
    }

    @Test
    fun binaryOrOtherEncodingIsLossy() {
        // Latin-1 "ü" and a UTF-16 byte order mark are not UTF-8: they would be saved as U+FFFD.
        assertTrue(decodeText(byteArrayOf(0x61, 0xFC.toByte()), StandardCharsets.UTF_8).second)
        assertTrue(decodeText(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x61, 0), StandardCharsets.UTF_8).second)
        // The same bytes read as Latin-1 round-trip.
        assertFalse(decodeText(byteArrayOf(0x61, 0xFC.toByte()), StandardCharsets.ISO_8859_1).second)
    }

    @Test
    fun narrowerEncodingCannotStoreEveryCharacter() {
        assertTrue(encodes(StandardCharsets.UTF_8, "€ 😀"))
        assertTrue(encodes(StandardCharsets.ISO_8859_1, "Grüße"))
        assertFalse(encodes(StandardCharsets.ISO_8859_1, "10 €"))
        assertFalse(encodes(StandardCharsets.US_ASCII, "ü"))
        assertFalse(encodes(Charset.forName("windows-1252"), "😀"))
    }
}
