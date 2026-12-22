/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.archive

import android.system.OsConstants
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java8.nio.file.FileSystemException
import java8.nio.file.Paths
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.provider.linux.LinuxFileSystemProvider
import me.zhanghai.android.libarchive.ArchiveException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArchiveExceptionExtensionsOsConstantsTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun interruptedArchiveErrorBecomesInterruptedIoException() {
        val source = ArchiveException(OsConstants.EINTR, "interrupted")
        val mapped = source.toFileSystemOrInterruptedIOException(archiveFile())

        assertTrue(mapped is InterruptedIOException)
        assertEquals("interrupted", mapped.message)
        assertSame(source, mapped.cause)
    }

    @Test
    fun passphraseErrorsBecomePasswordRequiredExceptions() {
        for (message in listOf("Incorrect passphrase", "Passphrase required for this entry")) {
            val source = ArchiveException(-1, message)
            val file = archiveFile()
            val mapped = source.toFileSystemOrInterruptedIOException(file)

            assertTrue(mapped is ArchivePasswordRequiredException)
            mapped as ArchivePasswordRequiredException
            assertEquals(file.toString(), mapped.file)
            assertEquals(message, mapped.reason)
            assertSame(source, mapped.cause)
        }
    }

    @Test
    fun otherArchiveErrorsBecomeFileSystemExceptions() {
        val source = ArchiveException(123, "damaged archive")
        val file = archiveFile()
        val mapped = source.toFileSystemOrInterruptedIOException(file)

        assertTrue(mapped is FileSystemException)
        mapped as FileSystemException
        assertEquals(file.toString(), mapped.file)
        assertEquals("damaged archive", mapped.reason)
        assertSame(source, mapped.cause)
    }

    @Test
    fun inputStreamForwardsAllSuccessfulOperations() {
        val delegate = RecordingInputStream(byteArrayOf(10, 20, 30, 40, 50))
        val stream = ArchiveExceptionInputStream(delegate, archiveFile())

        assertEquals(10, stream.read())
        val wholeBuffer = ByteArray(2)
        assertEquals(2, stream.read(wholeBuffer))
        assertArrayEquals(byteArrayOf(20, 30), wholeBuffer)
        stream.mark(10)
        val rangedBuffer = ByteArray(4)
        assertEquals(1, stream.read(rangedBuffer, 2, 1))
        assertEquals(40, rangedBuffer[2].toInt())
        stream.reset()
        assertEquals(1L, stream.skip(1))
        assertEquals(1, stream.available())
        assertTrue(stream.markSupported())
        stream.close()
        assertTrue(delegate.closed)
        assertTrue(delegate.markCalled)
        assertTrue(delegate.resetCalled)
    }

    @Test
    fun inputStreamMapsArchiveExceptionsFromEveryThrowingOperation() {
        val operations: List<(ArchiveExceptionInputStream) -> Unit> = listOf(
            { it.read() },
            { it.read(ByteArray(1)) },
            { it.read(ByteArray(2), 0, 1) },
            { it.skip(1) },
            { it.available() },
            { it.close() },
            { it.reset() }
        )
        for ((index, operation) in operations.withIndex()) {
            val source = ArchiveException(100 + index, "operation $index")
            val stream = ArchiveExceptionInputStream(AlwaysThrowInputStream(source), archiveFile())
            val mapped = assertThrows(IOException::class.java) { operation(stream) }
            assertTrue(mapped is FileSystemException)
            assertEquals("operation $index", (mapped as FileSystemException).reason)
            assertSame(source, mapped.cause)
        }
    }

    private fun archiveFile() = Paths.get(temporary.newFile().toURI())

    private class RecordingInputStream(bytes: ByteArray) : ByteArrayInputStream(bytes) {
        var closed = false
        var markCalled = false
        var resetCalled = false

        override fun mark(readAheadLimit: Int) {
            markCalled = true
            super.mark(readAheadLimit)
        }

        override fun reset() {
            resetCalled = true
            super.reset()
        }

        override fun close() {
            closed = true
            super.close()
        }
    }

    private class AlwaysThrowInputStream(private val exception: ArchiveException) : InputStream() {
        override fun read(): Int = throw exception

        override fun read(bytes: ByteArray): Int = throw exception

        override fun read(bytes: ByteArray, offset: Int, length: Int): Int = throw exception

        override fun skip(byteCount: Long): Long = throw exception

        override fun available(): Int = throw exception

        override fun close(): Unit = throw exception

        override fun reset(): Unit = throw exception
    }

    companion object {
        @JvmStatic
        @BeforeClass
        fun installFileSystemProvider() {
            runCatching { FileSystemProvider.installDefaultProvider(LinuxFileSystemProvider) }
        }
    }
}
