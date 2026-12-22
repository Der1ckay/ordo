/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import java8.nio.file.Paths
import me.zhanghai.android.files.player.installTestFileSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PathSettingsKeyTest {
    // Paths need the app's file system, which no other test may have installed yet when this one runs alone.
    private val storage = installTestFileSystem().let { Paths.get("/storage/emulated/0") }

    @Test fun folderKeepsItsPathAsKey() {
        // Existing "this folder only" choices are stored under the path and must stay valid.
        assertEquals("/storage/emulated/0", PathSettings.keyFor(storage, null))
    }

    @Test fun categoryDoesNotShareTheKeyOfTheFolderItSitsOn() {
        assertNotEquals(PathSettings.keyFor(storage, null), PathSettings.keyFor(storage, "IMAGES"))
        assertNotEquals(PathSettings.keyFor(storage, "IMAGES"), PathSettings.keyFor(storage, "VIDEOS"))
    }
}
