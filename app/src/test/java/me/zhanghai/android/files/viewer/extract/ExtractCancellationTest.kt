/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.extract

import java.io.Closeable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtractCancellationTest {
    @Test
    fun cancelDuringQueryOrOpenDoesNotWaitForProviderOrNeedAStream() {
        val background = mutableListOf<() -> Unit>()
        var signalled = false
        val cancellation = ExtractCancellation({ signalled = true }, background::add)
        cancellation.cancel()
        assertTrue(cancellation.isCancelled)
        assertFalse(signalled)
        cancellation.cancel()
        assertEquals(1, background.size)
        background.single().invoke()
        assertTrue(signalled)
    }

    @Test
    fun cancelDefersStreamClosureAndClosesLateProviderResults() {
        val background = mutableListOf<() -> Unit>()
        val cancellation = ExtractCancellation({}, background::add)
        var closed = false
        assertTrue(cancellation.register(Closeable { closed = true }))
        cancellation.cancel()
        assertFalse(closed)
        background.forEach { it() }
        assertTrue(closed)
        var lateClosed = false
        assertFalse(cancellation.register(Closeable { lateClosed = true }))
        assertTrue(lateClosed)
    }

    @Test
    fun blockedProviderCancellationDoesNotBlockClosingTheStream() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val cancellation = ExtractCancellation({
            entered.countDown()
            try {
                release.await()
            } finally {
                finished.countDown()
            }
        })
        cancellation.register(Closeable { closed.countDown() })
        try {
            cancellation.cancel()
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            assertTrue(closed.await(5, TimeUnit.SECONDS))
        } finally {
            release.countDown()
            assertTrue(finished.await(5, TimeUnit.SECONDS))
        }
    }

    @Test
    fun finishedResourcesAreNotClosedAgainOnCancel() {
        val background = mutableListOf<() -> Unit>()
        var closes = 0
        val resource = Closeable { closes++ }
        val cancellation = ExtractCancellation({}, background::add)
        assertTrue(cancellation.register(resource))
        cancellation.unregister(resource)
        resource.close()
        cancellation.cancel()
        background.forEach { it() }
        assertEquals(1, closes)
    }
}
