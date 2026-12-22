/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ScrollingViewOnApplyWindowInsetsListenerTest {
    @Test
    fun navigationBarInsetIsAddedToExistingPadding() {
        assertEquals(72, scrollingViewPadding(initialPadding = 24, systemInset = 48))
        assertEquals(24, scrollingViewPadding(initialPadding = 24, systemInset = 0))
    }
}
