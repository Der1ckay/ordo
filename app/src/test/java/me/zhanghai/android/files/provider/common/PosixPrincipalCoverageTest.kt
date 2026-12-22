/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PosixPrincipalCoverageTest {
    @Test fun identityTypeAndNonParcelMetadataBranchesAreExplicit() {
        val user = PosixUser(42, "name".toByteString())

        assertTrue(user == user)
        assertFalse(user.equals("not a principal"))
        assertEquals(0, user.describeContents())
    }
}
