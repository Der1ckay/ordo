/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import org.junit.Assert.*
import org.junit.Test

class UriAuthorityMoreTest {
    @Test fun hostOnlyAuthorityOmitsUserInfoAtSignAndPort() {
        val authority = UriAuthority(null, "example.com", null)

        assertEquals("example.com", authority.encode())
        assertEquals("example.com", authority.toString())
        assertEquals(UriAuthority(null, "", null), UriAuthority.EMPTY)
        assertEquals("", UriAuthority.EMPTY.toString())
    }

    @Test fun invalidHostIsReportedAsIllegalArgumentException() {
        val exception = assertThrows(IllegalArgumentException::class.java) {
            UriAuthority(null, "host with spaces", null).encode()
        }

        assertTrue(exception.cause is java.net.URISyntaxException)
    }
}
