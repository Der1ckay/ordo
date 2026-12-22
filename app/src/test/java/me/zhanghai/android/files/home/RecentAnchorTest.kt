/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

import java8.nio.file.Paths
import me.zhanghai.android.files.player.installTestFileSystem
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentAnchorTest {
    // Paths need the app's file system, which no other test may have installed yet when this one runs alone.
    init {
        installTestFileSystem()
    }

    @Test
    fun menuOnlyOpensForTheSameBoundPath() {
        val pressed = Paths.get("/storage/emulated/0/Pictures/pressed.jpg")

        assertTrue(recentAnchorMatches(pressed, pressed))
        assertFalse(recentAnchorMatches(pressed, Paths.get("/storage/emulated/0/Pictures/recycled.jpg")))
        assertFalse(recentAnchorMatches(pressed, null))
    }
}
