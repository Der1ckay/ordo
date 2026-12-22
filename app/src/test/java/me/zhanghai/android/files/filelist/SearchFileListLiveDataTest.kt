/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import java.io.File
import me.zhanghai.android.files.filejob.NioTestFileSystem
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.idleMainUntil
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.Failure
import me.zhanghai.android.files.util.Loading
import me.zhanghai.android.files.util.Success
import me.zhanghai.android.files.util.valueCompat
import org.junit.After
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.IOException
import java8.nio.file.FileSystem
import java8.nio.file.Path
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.provider.common.Searchable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SearchFileListLiveDataTest {
    @get:Rule val temporary = TemporaryFolder()

    private val fs = NioTestFileSystem()
    private var oldContent = false
    private var oldRegex = false

    @Before
    fun setUp() {
        useRobolectricApplication()
        oldContent = Settings.FILE_LIST_SEARCH_CONTENT.valueCompat
        oldRegex = Settings.FILE_LIST_SEARCH_REGEX.valueCompat
        Settings.FILE_LIST_SEARCH_CONTENT.putValue(false)
        Settings.FILE_LIST_SEARCH_REGEX.putValue(false)
    }

    @After
    fun tearDown() {
        Settings.FILE_LIST_SEARCH_CONTENT.putValue(oldContent)
        Settings.FILE_LIST_SEARCH_REGEX.putValue(oldRegex)
    }

    @Test
    fun contentSearchWalksSubfoldersCaseInsensitivelyAndReportsLoadingThenSuccess() {
        Settings.FILE_LIST_SEARCH_CONTENT.putValue(true)
        val directory = temporary.newFolder("search")
        File(directory, "Needle top.txt").writeText("top")
        File(directory, "ordinary.txt").writeText("a needle in content")
        File(directory, "unrelated.txt").writeText("nothing here")
        File(directory, "nested").apply { mkdir() }.resolve("NEEDLE deep.md").writeText("deep")
        val liveData = SearchFileListLiveData(fs.path(directory), "needle")
        val states = mutableListOf<Any>()
        liveData.observeForever { it?.let(states::add) }

        assertTrue(states.first() is Loading<*>)
        idleMainUntil { liveData.value is Success }
        assertEquals(
            setOf("Needle top.txt", "ordinary.txt", "NEEDLE deep.md"),
            liveData.value!!.value!!.map { it.path.fileName.toString() }.toSet()
        )
        liveData.close()
    }

    @Ignore("bug: ContentSearch.search treats a missing/unreadable search root as an empty folder (visitFileFailed continues), so the list ends in Success(empty) instead of Failure")
    @Test
    fun missingContentSearchRootEndsInFailureWithThePartialList() {
        Settings.FILE_LIST_SEARCH_CONTENT.putValue(true)
        val directory = File(temporary.root, "missing-content-root")
        val liveData = SearchFileListLiveData(fs.path(directory), "anything")
        liveData.observeForever {}

        idleMainUntil { liveData.value is Failure }

        assertEquals(emptyList<Any>(), liveData.value!!.value)
        assertTrue((liveData.value as Failure<*>).throwable is Exception)
        liveData.close()
    }

    private fun searchRoot(provider: PlainSearchProvider): Path {
        val root = mockk<Path>()
        val fileSystem = mockk<FileSystem>()
        every { root.fileSystem } returns fileSystem
        every { fileSystem.provider() } returns provider
        return root
    }

    @Test
    fun plainSearchShowsBatchesAsTheyArriveThenTheWholeResult() {
        val directory = temporary.newFolder("plain")
        val first = File(directory, "needle one.txt").apply { writeText("1") }
        val second = File(directory, "needle two.txt").apply { writeText("2") }
        val provider = mockk<PlainSearchProvider>()
        val root = searchRoot(provider)
        every { provider.search(root, "needle", 500L, any()) } answers {
            val listener = arg<(List<Path>) -> Unit>(3)
            listener(listOf(fs.path(first)))
            listener(listOf(fs.path(second)))
        }
        val liveData = SearchFileListLiveData(root, "needle")
        liveData.observeForever {}

        idleMainUntil { liveData.value is Success }

        assertEquals(
            listOf("needle one.txt", "needle two.txt"),
            liveData.value!!.value!!.map { it.path.fileName.toString() }
        )
        verify(exactly = 1) { provider.search(root, "needle", 500L, any()) }
        liveData.close()
    }

    @Test
    fun plainSearchThatThrowsEndsInFailureWithTheCause() {
        val provider = mockk<PlainSearchProvider>()
        val root = searchRoot(provider)
        every { provider.search(root, "x", 500L, any()) } throws IOException("server went away")
        val liveData = SearchFileListLiveData(root, "x")
        liveData.observeForever {}

        idleMainUntil { liveData.value is Failure }

        assertEquals("server went away", (liveData.value as Failure<*>).throwable.message)
        liveData.close()
    }
}

abstract class PlainSearchProvider : FileSystemProvider(), Searchable
