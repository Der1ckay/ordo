/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.net.URI
import org.junit.Assert.*
import org.junit.Test

class UriByteStringExtensionsTest {
    @Test fun createPercentEncodesBytesAndRoundTripsPathAndQuery() {
        val path = byteArrayOf('/'.code.toByte(), 'a'.code.toByte(), ' '.code.toByte(), 0xFF.toByte()).toByteString()
        val query = "x=one two&slash=/".toByteString()
        val uri = URI::class.create("demo", UriAuthority("u:p", "example.com", 22), path, query)
        assertEquals("demo://u:p@example.com:22/a%20%FF?x=one%20two&slash=/", uri.toString())
        assertArrayEquals(path.toBytes(), uri.decodedPathByteString!!.toBytes())
        assertEquals(query, uri.decodedQueryByteString)
    }

    @Test fun decodeAcceptsLowercaseHexAndRejectsMalformedEscapes() {
        assertEquals("/~", URI.create("x:///%7e").decodedPathByteString.toString())
        assertThrows(IllegalArgumentException::class.java) { URI.create("x:///").run { URI.create("x:///%").decodedPathByteString } }
        assertThrows(IllegalArgumentException::class.java) { URI.create("x:///%GG").decodedPathByteString }
        assertThrows(IllegalArgumentException::class.java) {
            URI::class.create("x", UriAuthority.EMPTY, "relative".toByteString(), null)
        }
    }

    @Test fun authorityEncodingEscapesUserInfoWhileDisplayIsReadable() {
        val authority = UriAuthority("user name", "example.com", 2022)
        assertEquals("user%20name@example.com:2022", authority.encode())
        assertEquals("user name@example.com:2022", authority.toString())
        assertEquals("", UriAuthority.EMPTY.encode())
    }
}
