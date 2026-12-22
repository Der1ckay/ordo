/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import java8.nio.file.Paths
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.navigation.BookmarkDirectories
import me.zhanghai.android.files.navigation.BookmarkDirectory
import me.zhanghai.android.files.provider.linux.LinuxFileSystemProvider
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.valueCompat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BookmarkDirectoriesTest {
    @Before
    fun setUp() {
        useRobolectricApplication()
        runCatching { FileSystemProvider.installDefaultProvider(LinuxFileSystemProvider) }
        Settings.BOOKMARK_DIRECTORIES.putValue(emptyList())
    }

    @After
    fun tearDown() {
        Settings.BOOKMARK_DIRECTORIES.putValue(emptyList())
    }

    @Test
    fun addMoveAndRemoveUpdateTheSavedBookmarkOrder() {
        val first = BookmarkDirectory("Named folder", Paths.get("/storage/emulated/0/First"))
        val second = BookmarkDirectory(null, Paths.get("/storage/emulated/0/Second"))
        val third = BookmarkDirectory("", Paths.get("/storage/emulated/0/Third"))

        BookmarkDirectories.add(first)
        BookmarkDirectories.add(second)
        BookmarkDirectories.add(third)
        assertEquals(listOf(first, second, third), Settings.BOOKMARK_DIRECTORIES.valueCompat)

        BookmarkDirectories.move(2, 0)
        assertEquals(listOf(third, first, second), Settings.BOOKMARK_DIRECTORIES.valueCompat)
        BookmarkDirectories.remove(first)
        assertEquals(listOf(third, second), Settings.BOOKMARK_DIRECTORIES.valueCompat)
        assertEquals("Third", Settings.BOOKMARK_DIRECTORIES.valueCompat.first().name)
        assertEquals("Second", Settings.BOOKMARK_DIRECTORIES.valueCompat.last().name)
    }
}
