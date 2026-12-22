/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.archive

import java8.nio.file.Paths
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.provider.linux.LinuxFileSystemProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArchivePasswordRequiredExceptionTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun fileAndReasonAreRetainedByTheFileSystemException() {
        val file = Paths.get(temporary.newFile("encrypted.zip").toURI())
        val exception = ArchivePasswordRequiredException(file, "Passphrase required")

        assertEquals(file.toString(), exception.file)
        assertNull(exception.otherFile)
        assertEquals("Passphrase required", exception.reason)
    }

    companion object {
        @JvmStatic
        @BeforeClass
        fun installFileSystemProvider() {
            runCatching { FileSystemProvider.installDefaultProvider(LinuxFileSystemProvider) }
        }
    }
}
