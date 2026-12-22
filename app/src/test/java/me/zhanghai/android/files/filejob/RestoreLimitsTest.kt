/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Guards of the backup restore: counts and sizes from an archive must not overflow, files stay in storage. */
class RestoreLimitsTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun countStopsBeforeOverflow() {
        assertEquals(1, incrementRestoreCount(0))
        assertEquals(Int.MAX_VALUE, incrementRestoreCount(Int.MAX_VALUE - 1))
        assertThrows { incrementRestoreCount(Int.MAX_VALUE) }
    }

    @Test
    fun sizeStopsBeforeOverflowAndRejectsNegatives() {
        assertEquals(30L, addRestoreSize(10, 20))
        assertEquals(Long.MAX_VALUE, addRestoreSize(Long.MAX_VALUE - 1, 1))
        assertThrows { addRestoreSize(Long.MAX_VALUE, 1) }
        assertThrows { addRestoreSize(0, -1) }
    }

    @Test
    fun fileInsideStorage() {
        val storage = folder.newFolder("storage")
        assertTrue(isCanonicallyInsideStorage(File(storage, "a/b.txt"), storage))
    }

    @Test
    fun storageItselfAndSiblingsWithThePrefixAreNotInside() {
        val storage = folder.newFolder("storage")
        assertFalse(isCanonicallyInsideStorage(storage, storage))
        assertFalse(isCanonicallyInsideStorage(File(folder.root, "storage-other/a.txt"), storage))
        assertFalse(isCanonicallyInsideStorage(File(storage, "../a.txt"), storage))
    }

    @Test
    fun symlinkOutOfStorageIsNotInside() {
        val storage = folder.newFolder("storage")
        val outside = folder.newFolder("outside")
        Files.createSymbolicLink(File(storage, "link").toPath(), outside.toPath())
        assertFalse(isCanonicallyInsideStorage(File(storage, "link/a.txt"), storage))
    }

    @Test
    fun storageReachedThroughASymlinkStillCounts() {
        val storage = folder.newFolder("storage")
        val alias = File(folder.root, "alias")
        Files.createSymbolicLink(alias.toPath(), storage.toPath())
        assertTrue(isCanonicallyInsideStorage(File(storage, "a.txt"), alias))
        assertTrue(isCanonicallyInsideStorage(File(alias, "a.txt"), storage))
    }

    private fun assertThrows(block: () -> Unit) {
        try {
            block()
        } catch (e: ArithmeticException) {
            return
        }
        throw AssertionError("expected ArithmeticException")
    }
}
