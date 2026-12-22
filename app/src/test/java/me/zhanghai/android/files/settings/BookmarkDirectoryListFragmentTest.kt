/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.view.View
import androidx.recyclerview.widget.RecyclerView
import java8.nio.file.Paths
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.R
import me.zhanghai.android.files.navigation.BookmarkDirectory
import me.zhanghai.android.files.provider.linux.LinuxFileSystemProvider
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.valueCompat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

@RunWith(RobolectricTestRunner::class)
class BookmarkDirectoryListFragmentTest {
    private lateinit var controller: ActivityController<BookmarkDirectoryListActivity>
    private val activity: BookmarkDirectoryListActivity
        get() = controller.get()
    private val fragment: BookmarkDirectoryListFragment
        get() = activity.supportFragmentManager.fragments.single() as BookmarkDirectoryListFragment

    @Before
    fun setUp() {
        useRobolectricApplication()
        runCatching { FileSystemProvider.installDefaultProvider(LinuxFileSystemProvider) }
        Settings.BOOKMARK_DIRECTORIES.putValue(emptyList())
        controller = Robolectric.buildActivity(BookmarkDirectoryListActivity::class.java).setup()
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) controller.pause().stop().destroy()
        Settings.BOOKMARK_DIRECTORIES.putValue(emptyList())
    }

    @Test
    fun emptyStateTracksBookmarkAddAndRemoval() {
        val root = fragment.requireView()
        val emptyView = root.findViewById<View>(R.id.emptyView)
        val recyclerView = root.findViewById<RecyclerView>(R.id.recyclerView)

        assertEquals(View.VISIBLE, emptyView.visibility)
        assertEquals(0, recyclerView.adapter!!.itemCount)
        Settings.BOOKMARK_DIRECTORIES.putValue(
            listOf(BookmarkDirectory("A very long custom folder name", Paths.get("/storage/emulated/0/Folder")))
        )
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals(1, recyclerView.adapter!!.itemCount)
        assertFalse(emptyView.visibility == View.VISIBLE)
        assertEquals("A very long custom folder name", Settings.BOOKMARK_DIRECTORIES.valueCompat.single().name)

        Settings.BOOKMARK_DIRECTORIES.putValue(emptyList())
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(0, recyclerView.adapter!!.itemCount)
        assertTrue(emptyView.visibility == View.VISIBLE)
    }
}
