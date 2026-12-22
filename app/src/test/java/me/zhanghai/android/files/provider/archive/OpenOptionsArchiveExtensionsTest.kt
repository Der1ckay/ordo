/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.archive

import java8.nio.file.StandardOpenOption
import me.zhanghai.android.files.provider.common.OpenOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class OpenOptionsArchiveExtensionsTest {
    @Test
    fun readOnlyAndNonMutatingOptionsAreAllowed() {
        options(read = true).checkForArchive()
        options(read = true, sparse = true, noFollowLinks = true).checkForArchive()
    }

    @Test
    fun everyMutatingOptionIsRejectedWithItsName() {
        val cases = listOf(
            options(write = true) to StandardOpenOption.WRITE,
            options(append = true) to StandardOpenOption.APPEND,
            options(truncateExisting = true) to StandardOpenOption.TRUNCATE_EXISTING,
            options(create = true) to StandardOpenOption.CREATE,
            options(createNew = true) to StandardOpenOption.CREATE_NEW,
            options(deleteOnClose = true) to StandardOpenOption.DELETE_ON_CLOSE,
            options(sync = true) to StandardOpenOption.SYNC,
            options(dsync = true) to StandardOpenOption.DSYNC
        )
        for ((options, option) in cases) {
            val exception = assertThrows(UnsupportedOperationException::class.java) {
                options.checkForArchive()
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
