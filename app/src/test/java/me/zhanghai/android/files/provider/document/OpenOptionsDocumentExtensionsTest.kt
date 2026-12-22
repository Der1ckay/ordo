/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.document

import java8.nio.file.StandardOpenOption
import me.zhanghai.android.files.provider.common.OpenOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class OpenOptionsDocumentExtensionsTest {
    @Test
    fun accessAndPositionOptionsProduceDocumentModes() {
        assertEquals("r", options(read = true).toDocumentMode())
        assertEquals("w", options(write = true).toDocumentMode())
        assertEquals("rw", options(read = true, write = true).toDocumentMode())
        assertEquals("wa", options(write = true, append = true).toDocumentMode())
        assertEquals("wt", options(write = true, truncateExisting = true).toDocumentMode())
        assertEquals(
            "rwat",
            options(read = true, write = true, append = true, truncateExisting = true)
                .toDocumentMode()
        )
    }

    @Test
    fun createOptionsMustHaveBeenHandledByTheCaller() {
        val create = assertThrows(AssertionError::class.java) {
            options(write = true, create = true).toDocumentMode()
        }
        val createNew = assertThrows(AssertionError::class.java) {
            options(write = true, createNew = true).toDocumentMode()
        }
        assertEquals(true, create.message!!.contains(StandardOpenOption.CREATE.toString()))
        assertEquals(true, createNew.message!!.contains(StandardOpenOption.CREATE_NEW.toString()))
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
                options.toDocumentMode()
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
