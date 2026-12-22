/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import org.junit.Assert.*
import org.junit.Test

class UriAuthorityTest {
    @Test fun encodingEscapesUserInfoWhileDisplayIsReadable() {
        val authority = UriAuthority("user name", "example.com", 2022)
        assertEquals("user%20name@example.com:2022", authority.encode())
        assertEquals("user name@example.com:2022", authority.toString())
        assertEquals("", UriAuthority.EMPTY.encode())
    }
}
