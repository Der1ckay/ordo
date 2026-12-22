/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import net.schmizz.concurrent.ExceptionChainer
import net.schmizz.concurrent.Promise
import net.schmizz.sshj.common.LoggerFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FutureExtensionsCoverageTest {
    private fun promise(): Promise<String, Exception> = Promise(
        "coverage",
        ExceptionChainer { throwable -> Exception(throwable) },
        LoggerFactory.DEFAULT
    )

    @Test fun mappedFutureForwardsCancellation() {
        val source = CompletableFuture<Int>()
        val mapped = source.map({ it + 1 })

        assertTrue(mapped.cancel(true))
        assertTrue(source.isCancelled)
    }

    @Test fun mappedFutureWrapsFailureFromExceptionTransformer() {
        val source = CompletableFuture<Int>().apply {
            completeExceptionally(IOException("source"))
        }
        val mapped = source.map({ it }) { throw IllegalStateException("transformer") }

        val exception = assertThrows(ExecutionException::class.java) { mapped.get() }
        assertEquals("transformer", exception.cause!!.message)
        assertEquals("source", exception.cause!!.suppressed.single().cause!!.message)
    }

    @Test fun promiseFutureCompletesAndExposesImmutableCancellationState() {
        val promise = promise()
        val future = promise.asFuture()
        assertFalse(future.isDone)
        assertFalse(future.isCancelled)
        assertFalse(future.cancel(true))

        promise.deliver("value")

        assertTrue(future.isDone)
        assertEquals("value", future.get())
        assertEquals("value", future.get(1, TimeUnit.SECONDS))
    }

    @Test fun promiseFutureUnwrapsTimeoutAndInterruptedCauses() {
        val timed = promise().asFuture()
        assertThrows(TimeoutException::class.java) { timed.get(1, TimeUnit.MILLISECONDS) }

        val interruptedCause = InterruptedException("interrupted")
        val interruptedPromise = promise().apply { deliverError(interruptedCause) }
        val thrown = assertThrows(InterruptedException::class.java) { interruptedPromise.asFuture().get() }
        assertSame(interruptedCause, thrown)
        assertFalse(Thread.currentThread().isInterrupted)
    }

    @Test fun promiseFutureWrapsOtherRetrievalFailures() {
        val cause = IOException("failed")
        val failed = promise().apply { deliverError(cause) }.asFuture()

        val exception = assertThrows(ExecutionException::class.java) { failed.get() }
        assertSame(cause, exception.cause!!.cause)
    }
}
