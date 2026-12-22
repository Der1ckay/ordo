/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import org.junit.Assert.*
import org.junit.Test

class ExceptionsTest {
    @Test fun threeArgumentExceptionsExposeFilesReasonAndMessage() {
        for (exception in listOf(
            IsDirectoryException("source", "target", "reason"),
            InvalidFileNameException("source", "target", "reason"),
            ReadOnlyFileSystemException("source", "target", "reason")
        )) {
            assertEquals("source", exception.file)
            assertEquals("target", exception.otherFile)
            assertEquals("reason", exception.reason)
            assertTrue(exception.message!!.contains("reason"))
        }
    }

    @Test fun singleArgumentExceptionsExposeFile() {
        assertEquals("directory", IsDirectoryException("directory").file)
        assertEquals("invalid", InvalidFileNameException("invalid").file)
        assertEquals("readonly", ReadOnlyFileSystemException("readonly").file)
        assertEquals("store", FileStoreNotFoundException("store").file)
    }
}
