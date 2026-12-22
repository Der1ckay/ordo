/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Test

class FutureExtensionsTest {
    @Test fun mapTransformsSuccessfulValueAndDelegatesState() {
        val source = CompletableFuture.completedFuture(4)
        val mapped = source.map({ it * 3 })
        assertTrue(mapped.isDone)
        assertFalse(mapped.isCancelled)
        assertEquals(12, mapped.get())
        assertEquals(12, mapped.get(1, TimeUnit.SECONDS))
    }

    @Test fun mapWrapsTransformFailureAndCanTransformSourceFailure() {
        val transformFailure = CompletableFuture.completedFuture(4).map<Int, Int>({ error("bad") })
        assertEquals("bad", assertThrows(ExecutionException::class.java) { transformFailure.get() }.cause!!.message)
        val source = CompletableFuture<Int>()
        source.completeExceptionally(IllegalArgumentException("source"))
        val mapped = source.map({ it }) { TimeoutException("changed") }
        assertEquals("changed", assertThrows(TimeoutException::class.java) { mapped.get() }.message)
    }

    @Test fun deferredFutureCompletesFailsAndCancels() {
        assertEquals("done", CompletableDeferred("done").asFuture().get())
        val failed = CompletableDeferred<String>().apply { completeExceptionally(IllegalStateException("failed")) }.asFuture()
        assertEquals("failed", assertThrows(ExecutionException::class.java) { failed.get() }.cause!!.message)
        val deferred = CompletableDeferred<String>()
        val cancelled = deferred.asFuture()
        assertTrue(cancelled.cancel(true))
        assertTrue(cancelled.isCancelled)
    }

    @Test fun deferredFutureTimesOutWhenIncomplete() {
        assertThrows(TimeoutException::class.java) {
            CompletableDeferred<String>().asFuture().get(1, TimeUnit.MILLISECONDS)
        }
    }
}
