/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.AccessMode
import java8.nio.file.DirectoryStream
import java8.nio.file.OpenOption
import java8.nio.file.attribute.BasicFileAttributes
import java8.nio.file.attribute.BasicFileAttributeView
import org.junit.Assert.assertThrows
import org.junit.Test

class DelegateSchemeFileSystemProviderCoverageTest {
    @Test fun everyUnavailableFileOperationThrowsNotImplementedError() {
        val fileSystem = JvmTestFileSystems.newFileSystem()
        val provider = DelegateSchemeFileSystemProvider("alias", fileSystem.provider())
        val path = fileSystem.getPath("/tmp/source")
        val target = fileSystem.getPath("/tmp/target")
        val filter = DirectoryStream.Filter<java8.nio.file.Path> { true }

        assertThrows(NotImplementedError::class.java) {
            provider.newByteChannel(path, emptySet<OpenOption>())
        }
        assertThrows(NotImplementedError::class.java) { provider.newDirectoryStream(path, filter) }
        assertThrows(NotImplementedError::class.java) { provider.createDirectory(path) }
        assertThrows(NotImplementedError::class.java) { provider.copy(path, target) }
        assertThrows(NotImplementedError::class.java) { provider.move(path, target) }
        assertThrows(NotImplementedError::class.java) { provider.isSameFile(path, target) }
        assertThrows(NotImplementedError::class.java) { provider.getFileStore(path) }
        assertThrows(NotImplementedError::class.java) { provider.checkAccess(path, AccessMode.READ) }
        assertThrows(NotImplementedError::class.java) {
            provider.getFileAttributeView(path, BasicFileAttributeView::class.java)
        }
        assertThrows(NotImplementedError::class.java) {
            provider.readAttributes(path, BasicFileAttributes::class.java)
        }
        assertThrows(NotImplementedError::class.java) { provider.readAttributes(path, "basic:*") }
        assertThrows(NotImplementedError::class.java) {
            provider.setAttribute(path, "basic:size", 0L)
        }
    }
}
