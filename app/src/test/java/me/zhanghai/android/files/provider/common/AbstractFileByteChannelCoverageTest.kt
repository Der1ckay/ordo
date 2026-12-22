/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.io.IOException
import java.io.InterruptedIOException
import java.nio.ByteBuffer
import java.nio.channels.ClosedChannelException
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AbstractFileByteChannelCoverageTest {
    private open class Channel(
        private val bytes: ByteArray = byteArrayOf(),
        shouldCancelRead: Boolean = true,
        joinCancelledRead: Boolean = false
    ) : AbstractFileByteChannel(false, shouldCancelRead, joinCancelledRead) {
        fun markClosed() = setClosed()
        override fun onRead(position: Long, size: Int): ByteBuffer {
            val start = position.coerceAtMost(bytes.size.toLong()).toInt()
            val end = (start + size).coerceAtMost(bytes.size)
            return ByteBuffer.wrap(bytes.copyOfRange(start, end))
        }
        override fun onWrite(position: Long, source: ByteBuffer) { source.position(source.limit()) }
        override fun onTruncate(size: Long) = Unit
        override fun onSize(): Long = bytes.size.toLong()
    }

    private class FutureChannel(private val future: Future<ByteBuffer>) : Channel() {
        override fun onReadAsync(position: Long, size: Int, timeoutMillis: Long): Future<ByteBuffer> =
            future
    }

    private class NotImplementedReadChannel : AbstractFileByteChannel(false) {
        override fun onWrite(position: Long, source: ByteBuffer) = Unit
        override fun onTruncate(size: Long) = Unit
        override fun onSize(): Long = 0
    }

    private class InterruptedFuture : Future<ByteBuffer> {
        override fun cancel(mayInterruptIfRunning: Boolean): Boolean = false
        override fun isCancelled(): Boolean = false
        override fun isDone(): Boolean = true
        override fun get(): ByteBuffer = throw InterruptedException("interrupted")
        override fun get(timeout: Long, unit: TimeUnit): ByteBuffer = get()
    }

    private class TrackingFuture : Future<ByteBuffer> {
        var cancelCalled = false
        var getCalled = false
        override fun cancel(mayInterruptIfRunning: Boolean): Boolean {
            cancelCalled = true
            return true
        }
        override fun isCancelled(): Boolean = cancelCalled
        override fun isDone(): Boolean = cancelCalled
        override fun get(): ByteBuffer {
            getCalled = true
            throw CancellationException()
        }
        override fun get(timeout: Long, unit: TimeUnit): ByteBuffer = get()
    }

    private class PendingReadChannel(private val pending: TrackingFuture) :
        Channel(shouldCancelRead = true, joinCancelledRead = true) {
        private var readCount = 0
        override fun onReadAsync(position: Long, size: Int, timeoutMillis: Long): Future<ByteBuffer> =
            if (readCount++ == 0) {
                CompletableFuture.completedFuture(ByteBuffer.wrap(byteArrayOf(1, 2, 3)))
            } else {
                pending
            }
    }

    @Test(timeout = 10_000) fun defaultAsyncReadCallsSynchronousHook() {
        Channel(byteArrayOf(7, 8)).use { channel ->
            val destination = ByteBuffer.allocate(2)
            assertEquals(2, channel.read(destination))
            assertArrayEquals(byteArrayOf(7, 8), destination.array())
        }
    }

    @Test fun defaultReadHookPropagatesItsNotImplementedError() {
        val channel = NotImplementedReadChannel()

        assertThrows(NotImplementedError::class.java) {
            channel.read(ByteBuffer.allocate(1))
        }
        channel.close()
    }

    @Test fun cancellationAndInterruptionBecomeInterruptedIoExceptions() {
        val cancelled = CompletableFuture<ByteBuffer>().apply { cancel(true) }
        assertTrue(assertThrows(InterruptedIOException::class.java) {
            FutureChannel(cancelled).read(ByteBuffer.allocate(1))
        }.cause is CancellationException)
        assertEquals("interrupted", assertThrows(InterruptedIOException::class.java) {
            FutureChannel(InterruptedFuture()).read(ByteBuffer.allocate(1))
        }.cause!!.message)
    }

    @Test fun ioFailureIsRethrownAndOtherFailureIsWrapped() {
        val expected = IOException("io")
        val ioFuture = CompletableFuture<ByteBuffer>().apply { completeExceptionally(expected) }
        assertSame(expected, assertThrows(IOException::class.java) {
            FutureChannel(ioFuture).read(ByteBuffer.allocate(1))
        })

        val runtime = IllegalStateException("runtime")
        val runtimeFuture = CompletableFuture<ByteBuffer>().apply { completeExceptionally(runtime) }
        assertSame(runtime, assertThrows(IOException::class.java) {
            FutureChannel(runtimeFuture).read(ByteBuffer.allocate(1))
        }.cause)
    }

    @Test fun repositionWithinBufferedDataReusesTheBuffer() {
        Channel(byteArrayOf(1, 2, 3)).use { channel ->
            val first = ByteBuffer.allocate(2)
            assertEquals(2, channel.read(first))
            channel.position(1)
            val second = ByteBuffer.allocate(2)
            assertEquals(2, channel.read(second))
            assertArrayEquals(byteArrayOf(2, 3), second.array())
        }
    }

    @Test fun closeCancelsAndJoinsAPendingRead() {
        val pending = TrackingFuture()
        val channel = PendingReadChannel(pending)
        assertEquals(1, channel.read(ByteBuffer.allocate(1)))

        channel.close()

        assertTrue(pending.cancelCalled)
        assertTrue(pending.getCalled)
    }

    @Test fun truncateValidatesNegativeSizeAndIgnoresGrowth() {
        val channel = Channel(byteArrayOf(1, 2, 3))

        assertThrows(IllegalArgumentException::class.java) { channel.truncate(-1) }
        assertSame(channel, channel.truncate(4))
        channel.force(false)
        channel.close()
    }

    @Test fun everyStatefulOperationRejectsAClosedChannel() {
        val channel = Channel()
        channel.markClosed()

        assertFalse(channel.isOpen)
        assertThrows(ClosedChannelException::class.java) { channel.read(ByteBuffer.allocate(1)) }
        assertThrows(ClosedChannelException::class.java) { channel.write(ByteBuffer.wrap(byteArrayOf(1))) }
        assertThrows(ClosedChannelException::class.java) { channel.position() }
        assertThrows(ClosedChannelException::class.java) { channel.position(1) }
        assertThrows(ClosedChannelException::class.java) { channel.size() }
        assertThrows(ClosedChannelException::class.java) { channel.truncate(0) }
        assertThrows(ClosedChannelException::class.java) { channel.force(false) }
    }
}
