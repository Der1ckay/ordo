/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.IOException
import java8.nio.file.FileSystem
import java8.nio.file.Path
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.provider.common.PathObservable
import me.zhanghai.android.files.provider.common.PathObservableProvider
import me.zhanghai.android.files.testing.idleMainUntil
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import android.os.Looper

abstract class ObservableProvider : FileSystemProvider(), PathObservableProvider

@RunWith(RobolectricTestRunner::class)
class PathObserverTest {
    private val provider = mockk<ObservableProvider>()
    private val path = mockk<Path>().also {
        val fileSystem = mockk<FileSystem>()
        every { it.fileSystem } returns fileSystem
        every { fileSystem.provider() } returns provider
    }

    @Test
    fun aChangeReportedByTheProviderIsDeliveredOnTheMainLooperAndCloseReleasesIt() {
        var observer: (() -> Unit)? = null
        val observable = mockk<PathObservable>(relaxed = true)
        every { observable.addObserver(any()) } answers { observer = firstArg() }
        every { provider.observe(path, 1000L) } returns observable
        var changes = 0

        val pathObserver = PathObserver(path) { changes++ }
        idleMainUntil { observer != null }
        assertEquals(0, changes)
        observer!!.invoke()
        observer!!.invoke()
        idleMainUntil { changes == 2 }

        pathObserver.close()
        pathObserver.close()
        idleMainUntil {
            runCatching { verify(exactly = 1) { observable.close() } }.isSuccess
        }
    }

    @Test
    fun aProviderThatCannotObserveOrFailsToStartIsIgnored() {
        every { provider.observe(path, 1000L) } throws UnsupportedOperationException()
        var changes = 0
        val unsupported = PathObserver(path) { changes++ }
        unsupported.close()

        every { provider.observe(path, 1000L) } throws IOException("no watch")
        val failing = PathObserver(path) { changes++ }
        failing.close()

        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, changes)
    }
}
