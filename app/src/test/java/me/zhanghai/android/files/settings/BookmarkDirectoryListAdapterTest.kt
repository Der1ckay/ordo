/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import java8.nio.file.Paths
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.navigation.BookmarkDirectory
import me.zhanghai.android.files.provider.linux.LinuxFileSystemProvider
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BookmarkDirectoryListAdapterTest {
    private val moved = mutableListOf<Pair<Int, Int>>()

    @Before
    fun setUp() {
        useRobolectricApplication()
        runCatching { FileSystemProvider.installDefaultProvider(LinuxFileSystemProvider) }
    }

    @Test
    fun bookmarkIdsStayStableAndDragCallbacksReportOnlyActualMoves() {
        val adapter = BookmarkDirectoryListAdapter(object : BookmarkDirectoryListAdapter.Listener {
            override fun editBookmarkDirectory(bookmarkDirectory: BookmarkDirectory) = Unit
            override fun moveBookmarkDirectory(fromPosition: Int, toPosition: Int) {
                moved += fromPosition to toPosition
            }
        })
        val first = BookmarkDirectory("First", Paths.get("/storage/emulated/0/First"))
        val second = BookmarkDirectory(null, Paths.get("/storage/emulated/0/Second"))
        adapter.replace(listOf(first, second))

        assertTrue(adapter.hasStableIds())
        assertEquals(listOf(first.id, second.id), (0 until adapter.itemCount).map(adapter::getItemId))
        assertEquals(2, adapter.itemCount)
        adapter.onMoveItem(1, 0)
        adapter.onMoveItem(0, 0)
        assertEquals(listOf(1 to 0), moved)
    }

    @Test
    fun dragIsAllowedAnywhereInHandleAndDropRangeIsUnrestricted() {
        var edited: BookmarkDirectory? = null
        val listener = object : BookmarkDirectoryListAdapter.Listener {
            override fun editBookmarkDirectory(bookmarkDirectory: BookmarkDirectory) {
                edited = bookmarkDirectory
            }
            override fun moveBookmarkDirectory(fromPosition: Int, toPosition: Int) = Unit
        }
        val adapter = BookmarkDirectoryListAdapter(listener)
        val item = BookmarkDirectory("Very long bookmark name", Paths.get("/storage/emulated/0/Long path"))
        adapter.replace(listOf(item))
        val parent = android.widget.FrameLayout(
            androidx.appcompat.view.ContextThemeWrapper(
                org.robolectric.RuntimeEnvironment.getApplication(),
                me.zhanghai.android.files.R.style.Theme_MaterialFiles
            )
        )
        val holder = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(holder, 0)
        val width = (411 * parent.resources.displayMetrics.density).toInt()
        val height = (89 * parent.resources.displayMetrics.density).toInt()
        holder.itemView.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(height, android.view.View.MeasureSpec.EXACTLY)
        )
        holder.itemView.layout(0, 0, width, height)

        assertNull(adapter.onGetItemDraggableRange(holder, 0))
        assertTrue(adapter.onCheckCanDrop(0, 100))
        val handle = holder.binding.dragHandleView
        assertTrue(
            adapter.onCheckCanStartDrag(holder, 0, handle.left + handle.width / 2, handle.top + handle.height / 2)
        )
        assertFalse(adapter.onCheckCanStartDrag(holder, 0, 0, 0))
        assertEquals(item.name, holder.binding.nameText.text.toString())
        assertEquals(item.path.toFile().path, holder.binding.pathText.text.toString())
        holder.binding.root.performClick()
        assertEquals(item, edited)
    }
}
