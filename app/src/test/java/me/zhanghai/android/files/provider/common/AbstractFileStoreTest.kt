/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.attribute.BasicFileAttributeView
import java8.nio.file.attribute.FileAttributeView
import org.junit.Assert.*
import org.junit.Test

class AbstractFileStoreTest {
    private class Store : AbstractFileStore() {
        override fun name() = "test"
        override fun type() = "memory"
        override fun isReadOnly() = false
        override fun getTotalSpace() = 100L
        override fun getUsableSpace() = 80L
        override fun getUnallocatedSpace() = 90L
        override fun supportsFileAttributeView(type: Class<out FileAttributeView>) =
            type == BasicFileAttributeView::class.java
        override fun supportsFileAttributeView(name: String) = name == "basic"
    }

    @Test fun attributeViewsDefaultToNullAndNamedAttributesAreUnsupported() {
        val store = Store()
        assertNull(store.getFileStoreAttributeView(java8.nio.file.attribute.FileStoreAttributeView::class.java))
        assertThrows(UnsupportedOperationException::class.java) { store.getAttribute("unknown") }
        assertEquals(100L, store.totalSpace)
        assertTrue(store.supportsFileAttributeView("basic"))
    }
}
