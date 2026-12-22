/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import org.junit.Assert.*
import org.junit.Test

class PosixPrincipalTest {
    @Test fun usersCompareByTypeIdAndByteName() {
        val user = PosixUser(1000, "alice".toByteString())
        val same = PosixUser(1000, "alice".toByteString())
        assertEquals("alice", user.name)
        assertEquals(user, same)
        assertEquals(user.hashCode(), same.hashCode())
        assertNotEquals(user, PosixUser(1001, "alice".toByteString()))
        assertNotEquals(user, PosixGroup(1000, "alice".toByteString()))
    }

    @Test fun nullPrincipalNameRemainsNull() {
        assertNull(PosixGroup(7, null).name)
    }
}
