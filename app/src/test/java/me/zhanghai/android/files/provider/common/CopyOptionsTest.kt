/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.CopyOption
import java8.nio.file.LinkOption
import java8.nio.file.StandardCopyOption
import org.junit.Assert.*
import org.junit.Test

class CopyOptionsTest {
    @Test fun allOptionsRoundTripIncludingProgress() {
        var progress = -1L
        val parsed = arrayOf<CopyOption>(
            StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES,
            StandardCopyOption.ATOMIC_MOVE, LinkOption.NOFOLLOW_LINKS,
            ProgressCopyOption(17) { progress = it }
        ).toCopyOptions()
        assertTrue(parsed.replaceExisting && parsed.copyAttributes && parsed.atomicMove && parsed.noFollowLinks)
        assertEquals(17L, parsed.progressIntervalMillis)
        parsed.progressListener!!(9)
        assertEquals(9L, progress)
        assertEquals(5, parsed.toArray().size)
    }

    @Test fun unknownOptionThrows() {
        val unknown = object : CopyOption { override fun toString() = "unknown" }
        assertThrows(UnsupportedOperationException::class.java) { arrayOf(unknown).toCopyOptions() }
    }
}
