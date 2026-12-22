/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.Paths
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.provider.linux.LinuxFileSystemProvider
import org.junit.Assert.*
import org.junit.BeforeClass
import org.junit.Test

class ByteStringListPathLinuxTest {
    companion object {
        @JvmStatic
        @BeforeClass
        fun installLinuxProviderForPurePathOperations() {
            runCatching { FileSystemProvider.installDefaultProvider(LinuxFileSystemProvider) }
        }
    }

    @Test fun linuxPathsExposeAndNormalizeByteStringComponents() {
        val path = Paths.get("/alpha/./beta/../gamma")
        assertTrue(path.isAbsolute)
        assertEquals("/alpha/gamma", path.normalize().toString())
        assertEquals("gamma", path.fileName.toString())
        assertEquals(listOf("alpha", ".", "beta", "..", "gamma"), (path as CovariantPath<*>).names.map { it.toString() })
    }

    @Test fun linuxAbsoluteTraversalCannotEscapeRoot() {
        assertEquals("/etc/passwd", Paths.get("/").resolve("../../etc/passwd").normalize().toString())
    }

    @Test fun linuxResolveRelativizePrefixesAndUriArePure() {
        val base = Paths.get("/a/b")
        val target = base.resolve("c")
        assertEquals("c", base.relativize(target).toString())
        assertTrue(target.startsWith("/a"))
        assertTrue(target.endsWith("b/c"))
        assertEquals("file:///a/b/c", target.toUri().toString())
    }
}
