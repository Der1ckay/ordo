/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.content.resolver

import java.io.FileNotFoundException
import java8.nio.file.AccessDeniedException
import java8.nio.file.FileSystemException
import java8.nio.file.NoSuchFileException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ResolverExceptionTest {
    @Test
    fun messageConstructorRetainsMessage() {
        assertEquals("resolver failed", ResolverException("resolver failed").message)
    }

    @Test
    fun fileNotFoundCauseMapsToNoSuchFileException() {
        val cause = FileNotFoundException("missing")
        val source = ResolverException(cause)
        val mapped = source.toFileSystemException("file", "other")

        assertTrue(mapped is NoSuchFileException)
        assertEquals("file", mapped.file)
        assertEquals("other", mapped.otherFile)
        assertEquals(source.message, mapped.reason)
        assertSame(source, mapped.cause)
    }

    @Test
    fun securityCauseMapsToAccessDeniedException() {
        val source = ResolverException(SecurityException("denied"))
        val mapped = source.toFileSystemException("file")

        assertTrue(mapped is AccessDeniedException)
        assertEquals("file", mapped.file)
        assertSame(source, mapped.cause)
    }

    @Test
    fun otherCauseMapsToGenericFileSystemException() {
        val source = ResolverException(IllegalStateException("broken"))
        val mapped = source.toFileSystemException(null)

        assertEquals(FileSystemException::class.java, mapped.javaClass)
        assertEquals(source.message, mapped.reason)
        assertSame(source, mapped.cause)
    }
}
