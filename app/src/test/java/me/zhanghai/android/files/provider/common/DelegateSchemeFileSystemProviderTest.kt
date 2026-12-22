/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.net.URI
import org.junit.Assert.*
import org.junit.Test

class DelegateSchemeFileSystemProviderTest {
    @Test fun schemeChangesWhileFileSystemAndPathCallsDelegate() {
        val fileSystem = JvmTestFileSystems.newFileSystem()
        val delegate = DelegateSchemeFileSystemProvider("alias", fileSystem.provider())
        val uri = URI.create("alias:///tmp/example")
        assertEquals("alias", delegate.scheme)
        assertSame(fileSystem, delegate.getFileSystem(uri))
        assertSame(fileSystem, delegate.newFileSystem(uri, emptyMap<String, Any>()))
        assertEquals("/tmp/example", delegate.getPath(uri).toString())
    }

    @Test fun directOperationsAreIntentionallyUnavailable() {
        val fileSystem = JvmTestFileSystems.newFileSystem()
        val delegate = DelegateSchemeFileSystemProvider("alias", fileSystem.provider())
        val path = fileSystem.getPath("/tmp/example")
        assertThrows(NotImplementedError::class.java) { delegate.delete(path) }
        assertThrows(NotImplementedError::class.java) { delegate.isHidden(path) }
    }
}
