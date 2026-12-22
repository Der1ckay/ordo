/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TerminalTest {
    @Test(timeout = 60_000)
    fun folderWithHashOrQuestionMarkKeepsItsWholePath() {
        val uri = termHereUri("/storage/emulated/0/C# notes?/100% fertig")
        assertEquals("/storage/emulated/0/C# notes?/100% fertig", uri.path)
        assertNull(uri.scheme)
        assertNull(uri.fragment)
        assertNull(uri.query)
    }
}
