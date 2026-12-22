/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WalkFileTreeSearchableMoreTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun matchingDirectoryNamesAndNestedFilesAreBothReported() {
        val matchingDirectory = folder.newFolder("Needle-directory")
        matchingDirectory.resolve("nested-needle.txt").writeText("data")
        val results = mutableListOf<String>()

        WalkFileTreeSearchable.search(
            JvmTestFileSystems.path(folder.root), "NEEDLE", Long.MAX_VALUE
        ) { batch -> results += batch.map { it.fileName.toString() } }

        assertEquals(
            setOf("Needle-directory", "nested-needle.txt"), results.toSet()
        )
    }

    @Test fun aRegularFileUsedAsTheSearchRootIsExcluded() {
        val file = folder.newFile("needle.txt")
        var calls = 0

        WalkFileTreeSearchable.search(
            JvmTestFileSystems.path(file), "needle", 0
        ) { calls++ }

        assertEquals(0, calls)
    }

    @Test fun missingSearchRootIsIgnoredAfterBothAttributeReadsFail() {
        val missing = folder.root.resolve("missing-needle")
        var calls = 0

        WalkFileTreeSearchable.search(
            JvmTestFileSystems.path(missing), "needle", 0
        ) { calls++ }

        assertEquals(0, calls)
        assertFalse(missing.exists())
    }
}
