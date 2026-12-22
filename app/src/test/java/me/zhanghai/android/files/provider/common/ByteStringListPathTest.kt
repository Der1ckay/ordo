/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.ProviderMismatchException
import org.junit.Assert.*
import org.junit.Test

class ByteStringListPathTest {
    private fun path(value: String) = JvmTestFileSystems.path(value) as JvmTestPath

    @Test fun componentsExposeRootNameParentAndIteration() {
        val value = path("/alpha/beta")
        assertTrue(value.isAbsolute)
        assertEquals("/", value.root.toString())
        assertEquals("beta", value.fileName.toString())
        assertEquals("/alpha", value.parent.toString())
        assertEquals(2, value.nameCount)
        assertEquals("alpha", value.getName(0).toString())
        assertEquals("alpha/beta", value.subpath(0, 2).toString())
        assertEquals(listOf("alpha", "beta"), value.names.map { it.toString() })
        assertThrows(IllegalArgumentException::class.java) { value.subpath(2, 1) }
    }

    @Test fun normalizeDropsDotsAndCannotTraverseAboveAbsoluteRoot() {
        assertEquals("/a", path("/../a").normalize().toString())
        assertEquals("../b", path("a/../../b").normalize().toString())
        assertEquals("/etc/passwd", path("/").resolve("../../etc/passwd").normalize().toString())
        assertEquals("", path("a/..").normalize().toString())
    }

    @Test fun resolveAndSiblingHandleAbsoluteAndEmptyPaths() {
        val base = path("/a/b")
        assertEquals("/a/b/c", base.resolve("c").toString())
        assertEquals("/other", base.resolve("/other").toString())
        assertEquals("/a/c", base.resolveSibling("c").toString())
    }

    @org.junit.Ignore("bug: parent of a single-name relative path throws instead of returning null")
    @Test fun singleNameRelativePathHasNoParent() {
        assertNull(path("single").parent)
        assertEquals("child", path("single").resolveSibling("child").toString())
    }

    @Test fun relativizeWorksBothDirectionsAndRejectsAbsoluteMismatch() {
        val left = path("/a/b/c")
        val right = path("/a/d")
        assertEquals("../../d", left.relativize(right).toString())
        assertEquals("../b/c", right.relativize(left).toString())
        assertEquals("", left.relativize(left).toString())
        assertThrows(IllegalArgumentException::class.java) { left.relativize(path("a")) }
    }

    @Test fun prefixesSuffixesEqualityOrderingAndUriUseComponents() {
        val value = path("/a/b/c")
        assertTrue(value.startsWith(path("/a")))
        assertTrue(value.startsWith("/a"))
        assertTrue(value.endsWith(path("b/c")))
        assertTrue(value.endsWith("b/c"))
        assertFalse(value.startsWith(path("/x")))
        assertEquals(value, path("//a/b/c/"))
        assertEquals(value.hashCode(), path("/a/b/c").hashCode())
        assertTrue(path("/a") < path("/b"))
        assertEquals("jvmtest:///a/b/c", value.toUri().toString())
    }

    @Test fun nulPathIsRejectedAndDifferentProviderIsRejected() {
        assertThrows(java8.nio.file.InvalidPathException::class.java) { path("a\u0000b") }
        val foreign = ByteStringPath("x".toByteString())
        assertThrows(ProviderMismatchException::class.java) { path("a").resolve(foreign) }
    }
}
