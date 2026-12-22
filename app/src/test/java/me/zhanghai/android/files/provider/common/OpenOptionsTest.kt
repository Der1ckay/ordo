/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.OpenOption
import java8.nio.file.StandardOpenOption
import org.junit.Assert.*
import org.junit.Test

class OpenOptionsTest {
    @Test fun defaultsAppendDeleteAndReadOnlyFlagsAreNormalized() {
        assertTrue(emptySet<OpenOption>().toOpenOptions().read)
        val append = setOf<OpenOption>(StandardOpenOption.APPEND).toOpenOptions()
        assertTrue(append.write && append.append)
        assertTrue(setOf<OpenOption>(StandardOpenOption.DELETE_ON_CLOSE).toOpenOptions().noFollowLinks)
        val readOnly = setOf<OpenOption>(StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING).toOpenOptions()
        assertTrue(readOnly.read)
        assertFalse(readOnly.create || readOnly.truncateExisting)
    }

    @Test fun incompatibleAndUnknownOptionsThrow() {
        assertThrows(IllegalStateException::class.java) {
            setOf<OpenOption>(StandardOpenOption.READ, StandardOpenOption.APPEND).toOpenOptions()
        }
        assertThrows(IllegalStateException::class.java) {
            setOf<OpenOption>(StandardOpenOption.APPEND, StandardOpenOption.TRUNCATE_EXISTING).toOpenOptions()
        }
        val unknown = object : OpenOption { override fun toString() = "unknown" }
        assertThrows(UnsupportedOperationException::class.java) { setOf(unknown).toOpenOptions() }
    }
}
