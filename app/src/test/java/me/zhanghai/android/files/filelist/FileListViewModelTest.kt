/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import android.os.Bundle
import java.io.File
import me.zhanghai.android.files.filejob.NioTestFileSystem
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.valueCompat
import org.junit.After
import me.zhanghai.android.files.file.asMimeType
import me.zhanghai.android.files.file.loadFileItem
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.testing.idleMainUntil
import me.zhanghai.android.files.util.Success
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FileListViewModelTest {
    @get:Rule val temporary = TemporaryFolder()

    private val fs = NioTestFileSystem()
    private var oldContent = false

    @Before
    fun setUp() {
        useRobolectricApplication()
        oldContent = Settings.FILE_LIST_SEARCH_CONTENT.valueCompat
        // Content search walks the folder with plain file-system calls; the plain search needs a remote provider.
        Settings.FILE_LIST_SEARCH_CONTENT.putValue(true)
    }

    @After
    fun tearDown() {
        Settings.FILE_LIST_SEARCH_CONTENT.putValue(oldContent)
    }

    @Test
    fun navigationKeepsScrollStateAndWalksTheBackStack() {
        val root = fs.path(temporary.newFolder("navigation"))
        val child = root.resolve("child")
        val grandchild = child.resolve("grandchild")
        val viewModel = FileListViewModel()

        assertFalse(viewModel.hasTrail)
        assertFalse(viewModel.navigateUp())
        viewModel.resetTo(root)
        // As in the app, the trail has a value before the breadcrumb is observed.
        viewModel.breadcrumbLiveData.observeForever {}
        assertTrue(viewModel.hasTrail)
        assertEquals(root, viewModel.currentPath)
        val rootState = Bundle().apply { putInt("position", 7) }
        val childState = Bundle().apply { putInt("position", 11) }

        viewModel.navigateTo(rootState, child)
        viewModel.navigateTo(childState, grandchild)
        assertEquals(grandchild, viewModel.currentPath)
        assertTrue(viewModel.canNavigateUpBreadcrumb)
        assertTrue(viewModel.navigateUp())
        assertEquals(child, viewModel.currentPath)
        assertSame(childState, viewModel.pendingState)
        assertNull(viewModel.pendingState)
        assertTrue(viewModel.navigateUp())
        assertEquals(root, viewModel.currentPath)
        assertSame(rootState, viewModel.pendingState)
        assertTrue(viewModel.navigateUp())
        while (viewModel.navigateUp()) {
            // Walk the remaining parents represented in the absolute trail.
        }
        assertFalse(viewModel.navigateUp())
    }

    @Test
    fun searchUiPickAndPermissionStateChangeOnlyAsRequested() {
        val viewModel = FileListViewModel()
        viewModel.resetTo(fs.path(temporary.newFolder("state")))
        val searchStates = mutableListOf<SearchState>()
        viewModel.searchStateLiveData.observeForever { it?.let(searchStates::add) }

        viewModel.search("a very long query ".repeat(100))
        val searching = viewModel.searchState
        assertTrue(searching.isSearching)
        assertEquals("a very long query ".repeat(100), searching.query)
        viewModel.search(searching.query)
        assertEquals(2, searchStates.size)
        viewModel.refreshSearch()
        assertEquals(3, searchStates.size)
        viewModel.stopSearching()
        viewModel.stopSearching()
        assertFalse(viewModel.searchState.isSearching)
        assertEquals("", viewModel.searchState.query)
        assertEquals(4, searchStates.size)

        viewModel.isSearchViewExpanded = true
        viewModel.searchViewQuery = "draft"
        viewModel.isStorageAccessRequested = true
        viewModel.isNotificationPermissionRequested = true
        assertTrue(viewModel.isSearchViewExpanded)
        assertEquals("draft", viewModel.searchViewQuery)
        assertTrue(viewModel.isStorageAccessRequested)
        assertTrue(viewModel.isNotificationPermissionRequested)

        val pick = PickOptions(
            PickOptions.Mode.CREATE_FILE, null, readOnly = false,
            mimeTypes = listOf("text/plain".asMimeType()), localOnly = true, allowMultiple = false,
            label = "Create"
        )
        viewModel.pickOptions = pick
        assertSame(pick, viewModel.pickOptions)
        viewModel.pickOptions = null
        assertNull(viewModel.pickOptions)
    }

    @Test
    fun selectionAddsRemovesReplacesAndClearsRealFileItems() {
        val directory = temporary.newFolder("selection")
        val first = fs.path(File(directory, "first.txt").apply { writeText("1") }).loadFileItem()
        val second = fs.path(File(directory, "second.txt").apply { writeText("2") }).loadFileItem()
        val viewModel = FileListViewModel()
        viewModel.resetTo(fs.path(directory))

        viewModel.selectFile(first, true)
        viewModel.selectFiles(fileItemSetOf(first, second), true)
        assertEquals(fileItemSetOf(first, second), viewModel.selectedFiles)
        viewModel.selectFile(first, false)
        assertEquals(fileItemSetOf(second), viewModel.selectedFiles)
        viewModel.replaceSelectedFiles(fileItemSetOf(first))
        assertEquals(fileItemSetOf(first), viewModel.selectedFiles)
        viewModel.clearSelectedFiles()
        viewModel.clearSelectedFiles()
        assertTrue(viewModel.selectedFiles.isEmpty())

        viewModel.clearPasteState()
        viewModel.addToPasteState(copy = true, fileItemSetOf(first))
        viewModel.addToPasteState(copy = true, fileItemSetOf(second))
        assertTrue(viewModel.pasteState.copy)
        assertEquals(fileItemSetOf(first, second), viewModel.pasteState.files)
        viewModel.addToPasteState(copy = false, fileItemSetOf(second))
        assertFalse(viewModel.pasteState.copy)
        assertEquals(fileItemSetOf(second), viewModel.pasteState.files)
        viewModel.clearPasteState()
        assertTrue(viewModel.pasteState.files.isEmpty())
    }

    @Test
    fun startingAndStoppingSearchSwitchesBetweenFolderAndRecursiveResults() {
        val directory = temporary.newFolder("switch-search")
        File(directory, "top.txt").writeText("top")
        File(directory, "nested").apply { mkdir() }.resolve("needle.txt").writeText("needle")
        val viewModel = FileListViewModel()
        viewModel.resetTo(fs.path(directory))
        viewModel.fileListLiveData.observeForever {}
        idleMainUntil { viewModel.fileListLiveData.value is Success }
        assertEquals(
            setOf("top.txt", "nested"),
            viewModel.fileListStateful.value!!.map { it.path.fileName.toString() }.toSet()
        )

        viewModel.search("needle")
        idleMainUntil {
            viewModel.fileListLiveData.value is Success &&
                viewModel.fileListStateful.value!!.map { it.path.fileName.toString() } == listOf("needle.txt")
        }
        viewModel.reload()
        idleMainUntil { viewModel.fileListLiveData.value is Success }

        viewModel.stopSearching()
        idleMainUntil {
            viewModel.fileListLiveData.value is Success &&
                viewModel.fileListStateful.value!!.map { it.path.fileName.toString() }.toSet() ==
                setOf("top.txt", "nested")
        }
    }
}
