/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import java8.nio.file.Paths
import me.zhanghai.android.files.player.installTestFileSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveSkippedChildTest {
    init {
        installTestFileSystem()
    }

    @Test
    fun skippedChildRetainsItsDirectoryAndParentsThroughMovedRoot() {
        val root = Paths.get("/source")
        val retainedDirectories = mutableSetOf<String>()

        retainDirectoryAndParents(root.resolve("parent/child"), root, retainedDirectories)

        assertEquals(setOf("/source/parent/child", "/source/parent", "/source"), retainedDirectories)
        assertFalse(shouldDeleteMovedDirectory(root.resolve("parent/child"), retainedDirectories))
        assertFalse(shouldDeleteMovedDirectory(root.resolve("parent"), retainedDirectories))
        assertFalse(shouldDeleteMovedDirectory(root, retainedDirectories))
        assertTrue(shouldDeleteMovedDirectory(root.resolve("moved-sibling"), retainedDirectories))
    }
}
