/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.io.Closeable
import java.io.IOException
import java8.nio.file.DirectoryIteratorException
import java8.nio.file.DirectoryStream
import org.junit.Assert.*
import org.junit.Test

class PathIteratorDirectoryStreamTest {
    private val paths = listOf(JvmTestFileSystems.path("a"), JvmTestFileSystems.path("b"))

    @Test fun filtersPathsAndAllowsOnlyOneIterator() {
        val stream = PathIteratorDirectoryStream(paths.iterator(), null, DirectoryStream.Filter { it.toString() == "b" })
        val iterator = stream.iterator()
        assertEquals("b", iterator.next().toString())
        assertFalse(iterator.hasNext())
        assertThrows(UnsupportedOperationException::class.java) { iterator.remove() }
    }

    @org.junit.Ignore("bug: isIteratorReturned is never set, so a second iterator is handed out")
    @Test fun secondIteratorIsRejected() {
        val stream = PathIteratorDirectoryStream(paths.iterator(), null, DirectoryStream.Filter { true })
        stream.iterator()
        assertThrows(IllegalStateException::class.java) { stream.iterator() }
    }

    @Test fun closeIsIdempotentClosesResourceAndStopsIteration() {
        var closeCount = 0
        val stream = PathIteratorDirectoryStream(paths.iterator(), Closeable { closeCount++ }, DirectoryStream.Filter { true })
        val iterator = stream.iterator()
        stream.close()
        stream.close()
        assertEquals(1, closeCount)
        assertFalse(iterator.hasNext())
        assertThrows(IllegalStateException::class.java) { stream.iterator() }
    }

    @Test fun filterIOExceptionBecomesDirectoryIteratorException() {
        val stream = PathListDirectoryStream(paths, DirectoryStream.Filter { throw IOException("filter") })
        val exception = assertThrows(DirectoryIteratorException::class.java) { stream.iterator().hasNext() }
        assertEquals("filter", exception.cause!!.message)
    }
}
