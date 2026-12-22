/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class MaxWidthFrameLayoutTest {
    @Test fun cappedWidth_phoneStaysFullWidth() {
        assertEquals(412, cappedWidth(412, 840))
    }

    @Test fun cappedWidth_tabletStopsAtMaximum() {
        assertEquals(840, cappedWidth(924, 840))
        assertEquals(840, cappedWidth(1480, 840))
    }
}
