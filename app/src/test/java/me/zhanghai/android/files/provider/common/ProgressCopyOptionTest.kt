/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import org.junit.Assert.*
import org.junit.Test

class ProgressCopyOptionTest {
    @Test fun storesIntervalAndInvokesListener() {
        var copied = 0L
        val option = ProgressCopyOption(25) { copied = it }
        assertEquals(25L, option.intervalMillis)
        option.listener(12)
        assertEquals(12L, copied)
    }
}
