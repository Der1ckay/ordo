/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.content

import java8.nio.file.StandardOpenOption
import me.zhanghai.android.files.provider.common.OpenOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class OpenOptionsContentExtensionsTest {
    @Test
    fun accessAndPositionOptionsProduceContentModes() {
        assertEquals("r", options(read = true).toContentMode())
        assertEquals("w", options(write = true).toContentMode())
        assertEquals("rw", options(read = true, write = true).toContentMode())
        assertEquals("wa", options(write = true, append = true).toContentMode())
        assertEquals("wt", options(write = true, truncateExisting = true).toContentMode())
    }

    @Test
    fun createIsIgnoredButCreateNewIsUnsupported() {
        assertEquals("w", options(write = true, create = true).toContentMode())
        val exception = assertThrows(UnsupportedOperationException::class.java) {
            options(write = true, createNew = true).toContentMode()
        }
        assertEquals(StandardOpenOption.CREATE_NEW.toString(), exception.message)
    }

    @Test
    fun closeAndSynchronizationOptionsAreUnsupported() {
        val cases = listOf(
            options(read = true, deleteOnClose = true) to StandardOpenOption.DELETE_ON_CLOSE,
            options(read = true, sync = true) to StandardOpenOption.SYNC,
            options(read = true, dsync = true) to StandardOpenOption.DSYNC
        )
        for ((options, option) in cases) {
            val exception = assertThrows(UnsupportedOperationException::class.java) {
                options.toContentMode()
            }
            assertEquals(option.toString(), exception.message)
        }
    }

    private fun options(
        read: Boolean = false,
        write: Boolean = false,
        append: Boolean = false,
        truncateExisting: Boolean = false,
        create: Boolean = false,
        createNew: Boolean = false,
        deleteOnClose: Boolean = false,
        sparse: Boolean = false,
        sync: Boolean = false,
        dsync: Boolean = false,
        noFollowLinks: Boolean = false
    ) = OpenOptions(
        read, write, append, truncateExisting, create, createNew, deleteOnClose, sparse, sync,
        dsync, noFollowLinks
    )
}
