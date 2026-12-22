/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import org.junit.Assert.assertEquals
import org.junit.Test

class CopyMoveTypeTest {
    @Test
    fun eachTypePicksItsOwnText() {
        assertEquals(1, CopyMoveType.COPY.getResourceId(1, 2, 3))
        assertEquals(2, CopyMoveType.EXTRACT.getResourceId(1, 2, 3))
        assertEquals(3, CopyMoveType.MOVE.getResourceId(1, 2, 3))
    }
}
