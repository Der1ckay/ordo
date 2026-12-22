/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import org.junit.Assert.*
import org.junit.Test

class ByteStringPathTest {
    @Test fun exposesOriginalByteStringAndText() {
        val bytes = byteArrayOf('a'.code.toByte(), 0xFF.toByte()).toByteString()
        val path = ByteStringPath(bytes)
        assertSame(bytes, path.toByteString())
        assertEquals(bytes.toString(), path.toString())
    }

    @Test fun pathOperationsAreExplicitlyUnsupported() {
        val path = ByteStringPath("x".toByteString())
        assertThrows(UnsupportedOperationException::class.java) { path.fileSystem }
        assertThrows(UnsupportedOperationException::class.java) { path.normalize() }
        assertThrows(UnsupportedOperationException::class.java) { path.toUri() }
        assertThrows(UnsupportedOperationException::class.java) { path.compareTo(path) }
    }
}
