/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import android.content.Context
import android.widget.LinearLayout
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.isVisible
import java8.nio.file.Path
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.databinding.BreadcrumbItemBinding
import me.zhanghai.android.files.player.installTestFileSystem
import me.zhanghai.android.files.provider.archive.createArchiveRootPath
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BreadcrumbLayoutTest {
    private val listener = RecordingListener()

    @Before
    fun setUp() {
        useRobolectricApplication()
        installTestFileSystem()
    }

    @Test
    fun rootDeepAndArchiveItemsRenderAndNavigateToTheirPaths() {
        val root = Paths.get("/")
        val storage = Paths.get("/storage")
        val deep = Paths.get("/storage/documents/reports")
        val archive = Paths.get("/downloads/backup.zip").createArchiveRootPath()
        val layout = BreadcrumbLayout(RuntimeEnvironment.getApplication()).apply {
            setListener(listener)
            setData(
                BreadcrumbData(
                    listOf(root, storage, deep, archive),
                    listOf("Root", "Storage", "Reports", "backup.zip").map { label ->
                        { _: Context -> label }
                    },
                    selectedIndex = 3
                )
            )
        }
        val items = layout.getChildAt(0) as LinearLayout

        assertEquals(4, items.childCount)
        assertEquals("Root", bindingAt(items, 0).text.text.toString())
        assertEquals("Reports", bindingAt(items, 2).text.text.toString())
        assertEquals("backup.zip", bindingAt(items, 3).text.text.toString())
        assertTrue(items.getChildAt(3).isActivated)
        assertFalse(bindingAt(items, 3).arrowImage.isVisible)
        assertTrue(bindingAt(items, 0).arrowImage.isVisible)

        items.getChildAt(3).performClick()
        assertTrue(listener.navigated.isEmpty())
        items.getChildAt(2).performClick()
        assertEquals(listOf(deep), listener.navigated)
        items.getChildAt(0).performClick()
        assertEquals(listOf(deep, root), listener.navigated)
        val menu = menuAt(items, 3)
        assertTrue(menu.menu.performIdentifierAction(R.id.action_copy_path, 0))
        assertEquals(listOf(archive), listener.copied)
        assertTrue(menu.menu.performIdentifierAction(R.id.action_open_in_new_task, 0))
        assertEquals(listOf(archive), listener.openedInNewTask)
    }

    private fun bindingAt(items: LinearLayout, index: Int): BreadcrumbItemBinding =
        tagAt(items, index).first

    private fun menuAt(items: LinearLayout, index: Int): PopupMenu =
        tagAt(items, index).second

    @Suppress("UNCHECKED_CAST")
    private fun tagAt(items: LinearLayout, index: Int): Pair<BreadcrumbItemBinding, PopupMenu> =
        items.getChildAt(index).tag as Pair<BreadcrumbItemBinding, PopupMenu>

    private class RecordingListener : BreadcrumbLayout.Listener {
        val navigated = mutableListOf<Path>()
        val copied = mutableListOf<Path>()
        val openedInNewTask = mutableListOf<Path>()

        override fun navigateTo(path: Path) {
            navigated.add(path)
        }

        override fun copyPath(path: Path) {
            copied.add(path)
        }

        override fun openInNewTask(path: Path) {
            openedInNewTask.add(path)
        }
    }
}
