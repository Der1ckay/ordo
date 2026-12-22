/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import java.io.IOException
import java8.nio.file.attribute.FileAttributeView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import me.zhanghai.android.files.provider.common.PosixFileStore
import me.zhanghai.android.files.util.ActionState
import me.zhanghai.android.files.util.isFinished
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** "Make writable" in the error dialog of a job that hit a read-only file system. */
@OptIn(ExperimentalCoroutinesApi::class)
class FileJobErrorViewModelTest {
    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class Store(private val failure: IOException? = null) : PosixFileStore() {
        var currentlyReadOnly = true
        override fun refresh() = Unit
        override fun setReadOnly(readOnly: Boolean) {
            failure?.let { throw it }
            currentlyReadOnly = readOnly
        }
        override fun name(): String = "test"
        override fun type(): String = "test"
        override fun isReadOnly(): Boolean = currentlyReadOnly
        override fun getTotalSpace(): Long = 0
        override fun getUsableSpace(): Long = 0
        override fun getUnallocatedSpace(): Long = 0
        override fun supportsFileAttributeView(type: Class<out FileAttributeView>): Boolean = false
        override fun supportsFileAttributeView(name: String): Boolean = false
    }

    private fun FileJobErrorViewModel.finished() = runBlocking {
        withTimeout(5_000) { remountState.first { it.isFinished } }
    }

    @Test
    fun remountMakesTheStoreWritableAndCanBeRepeated() {
        val viewModel = FileJobErrorViewModel()
        val store = Store()
        viewModel.remount(store)
        assertEquals(ActionState.Success<PosixFileStore, Unit>(store, Unit), viewModel.finished())
        assertFalse(store.currentlyReadOnly)
        viewModel.finishRemounting()
        assertTrue(viewModel.remountState.value is ActionState.Ready)
        viewModel.remount(store)
        assertTrue(viewModel.finished() is ActionState.Success)
    }

    @Test
    fun failedRemountReportsTheError() {
        val viewModel = FileJobErrorViewModel()
        val failure = IOException("mount: permission denied")
        val store = Store(failure)
        viewModel.remount(store)
        val state = viewModel.finished() as ActionState.Error
        // Coroutines may hand back a copy with a recovered stack trace.
        assertTrue(state.throwable is IOException)
        assertEquals(failure.message, state.throwable.message)
        assertTrue(store.currentlyReadOnly)
    }
}
