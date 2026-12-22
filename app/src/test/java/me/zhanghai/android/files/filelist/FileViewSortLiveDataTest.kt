/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import androidx.lifecycle.MutableLiveData
import java8.nio.file.Path
import java8.nio.file.Paths
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.valueCompat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FileViewSortLiveDataTest {
    private lateinit var path: MutableLiveData<Path>
    private lateinit var first: Path
    private lateinit var second: Path
    private lateinit var oldViewType: FileViewType
    private lateinit var oldSortOptions: FileSortOptions

    @Before
    fun setUp() {
        useRobolectricApplication()
        oldViewType = Settings.FILE_LIST_VIEW_TYPE.valueCompat
        oldSortOptions = Settings.FILE_LIST_SORT_OPTIONS.valueCompat
        Settings.FILE_LIST_VIEW_TYPE.putValue(FileViewType.LIST)
        Settings.FILE_LIST_SORT_OPTIONS.putValue(
            FileSortOptions(FileSortOptions.By.NAME, FileSortOptions.Order.ASCENDING, true)
        )
        val unique = System.nanoTime().toString()
        first = Paths.get("/test/file-list-settings/$unique/first")
        second = Paths.get("/test/file-list-settings/$unique/second")
        path = MutableLiveData(first)
    }

    @After
    fun tearDown() {
        Settings.FILE_LIST_VIEW_TYPE.putValue(oldViewType)
        Settings.FILE_LIST_SORT_OPTIONS.putValue(oldSortOptions)
    }

    @Test
    fun globalValuesApplyUntilTheCurrentPathGetsItsOwnValues() {
        val viewType = FileViewTypeLiveData(path)
        val sort = FileSortOptionsLiveData(path)
        val specific = FileViewSortPathSpecificLiveData(path)
        viewType.observeForever {}
        sort.observeForever {}
        specific.observeForever {}

        assertEquals(FileViewType.LIST, viewType.value)
        assertEquals(FileSortOptions.By.NAME, sort.value!!.by)
        assertFalse(specific.value!!)

        specific.putValue(true)
        viewType.putValue(FileViewType.GRID_LARGE)
        sort.putBy(FileSortOptions.By.SIZE)
        sort.putOrder(FileSortOptions.Order.DESCENDING)
        sort.putIsDirectoriesFirst(false)
        assertTrue(specific.value!!)
        assertEquals(FileViewType.GRID_LARGE, viewType.value)
        assertEquals(
            FileSortOptions(FileSortOptions.By.SIZE, FileSortOptions.Order.DESCENDING, false), sort.value
        )

        path.value = second
        assertFalse(specific.value!!)
        assertEquals(FileViewType.LIST, viewType.value)
        assertEquals(FileSortOptions.By.NAME, sort.value!!.by)

        path.value = first
        assertTrue(specific.value!!)
        assertEquals(FileViewType.GRID_LARGE, viewType.value)
        assertEquals(FileSortOptions.By.SIZE, sort.value!!.by)
        specific.putValue(false)
        assertFalse(specific.value!!)
        assertEquals(FileViewType.LIST, viewType.value)
        assertEquals(FileSortOptions.By.NAME, sort.value!!.by)
    }

    @Test
    fun virtualListsKeepSettingsApartEvenOnTheSamePath() {
        val unique = System.nanoTime().toString()
        val photos = FileViewSortPathSpecificLiveData(path, "photos-$unique")
        val videos = FileViewSortPathSpecificLiveData(path, "videos-$unique")
        val photoType = FileViewTypeLiveData(path, "photos-$unique")
        val videoType = FileViewTypeLiveData(path, "videos-$unique")
        photos.observeForever {}
        videos.observeForever {}
        photoType.observeForever {}
        videoType.observeForever {}

        photos.putValue(true)
        photoType.putValue(FileViewType.GRID_SMALL)

        assertTrue(photos.value!!)
        assertFalse(videos.value!!)
        assertEquals(FileViewType.GRID_SMALL, photoType.value)
        assertEquals(FileViewType.LIST, videoType.value)
    }
}
