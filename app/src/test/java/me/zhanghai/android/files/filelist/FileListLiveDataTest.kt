/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import java.io.File
import me.zhanghai.android.files.filejob.NioTestFileSystem
import me.zhanghai.android.files.testing.idleMainUntil
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.Failure
import me.zhanghai.android.files.util.Loading
import me.zhanghai.android.files.util.Success
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FileListLiveDataTest {
    @get:Rule val temporary = TemporaryFolder()

    // The Linux provider needs native syscalls; this one maps the same calls to java.nio on the real folder.
    private val fs = NioTestFileSystem()

    @Before
    fun setUp() = useRobolectricApplication()

    @Test
    fun loadsARealDirectoryAndKeepsTheOldListWhenReloadFails() {
        val directory = temporary.newFolder("list")
        File(directory, "alpha.txt").writeText("alpha")
        File(directory, "empty").mkdir()
        val liveData = FileListLiveData(fs.path(directory))
        val states = mutableListOf<Any>()
        liveData.observeForever { it?.let(states::add) }

        assertTrue(states.first() is Loading<*>)
        idleMainUntil { liveData.value is Success }
        val loaded = (liveData.value as Success<List<me.zhanghai.android.files.file.FileItem>>).value
        assertEquals(setOf("alpha.txt", "empty"), loaded.map { it.path.fileName.toString() }.toSet())

        directory.deleteRecursively()
        liveData.loadValue()
        assertTrue(liveData.value is Loading)
        assertSame(loaded, liveData.value!!.value)
        idleMainUntil { liveData.value is Failure }
        val failure = liveData.value as Failure<List<me.zhanghai.android.files.file.FileItem>>
        assertSame(loaded, failure.value)
        assertTrue(failure.throwable is Exception)
        liveData.close()
    }

    @Test
    fun quietReloadDoesNotReplaceAVisibleSuccessWithLoading() {
        val directory = temporary.newFolder("quiet")
        File(directory, "one.txt").writeText("one")
        val liveData = FileListLiveData(fs.path(directory))
        liveData.observeForever {}
        idleMainUntil { liveData.value is Success }
        val showing = liveData.value

        liveData.loadValue(quiet = true)

        assertSame(showing, liveData.value)
        idleMainUntil { liveData.value is Success }
        assertEquals(listOf("one.txt"), liveData.value!!.value!!.map { it.path.fileName.toString() })
        liveData.close()
    }
}
