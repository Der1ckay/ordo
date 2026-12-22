/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import android.os.Bundle
import me.zhanghai.android.files.filejob.NioTestFileSystem
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class BreadcrumbLiveDataTest {
    @get:Rule val temporary = TemporaryFolder()

    private val fs = NioTestFileSystem()

    @Before
    fun setUp() {
        useRobolectricApplication()
    }

    @Test
    fun breadcrumbKeepsTheWholeTrailWhileSelectionWalksToItsParent() {
        val root = fs.path(temporary.newFolder("crumbs"))
        val child = root.resolve("a very long folder name ".repeat(20))
        val trail = TrailLiveData()
        val breadcrumb = BreadcrumbLiveData(trail)
        // As in the app, the trail has a value before anyone observes the breadcrumb.
        trail.resetTo(root)
        breadcrumb.observeForever {}
        trail.navigateTo(Bundle(), child)
        val atChild = breadcrumb.value!!

        assertEquals(child, atChild.paths.last())
        assertEquals(atChild.paths.lastIndex, atChild.selectedIndex)
        assertEquals(
            child.fileName.toString(),
            atChild.nameProducers.last()(RuntimeEnvironment.getApplication())
        )

        assertTrue(trail.navigateUp())
        val atParent = breadcrumb.value!!
        assertEquals(atChild.paths, atParent.paths)
        assertEquals(atChild.selectedIndex - 1, atParent.selectedIndex)
    }
}
