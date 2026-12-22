/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.OpenOption
import java8.nio.file.StandardOpenOption
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenOptionsCoverageTest {
    @Test fun arrayConversionPreservesSparseAndSynchronizationFlags() {
        val options = arrayOf<OpenOption>(
            StandardOpenOption.WRITE,
            StandardOpenOption.SPARSE,
            StandardOpenOption.SYNC,
            StandardOpenOption.DSYNC
        ).toOpenOptions()

        assertTrue(options.write)
        assertTrue(options.sparse)
        assertTrue(options.sync)
        assertTrue(options.dsync)
        assertFalse(options.read)
    }
}
