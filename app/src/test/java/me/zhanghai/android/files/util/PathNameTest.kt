/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PathNameTest {
    @Test
    fun newFileNameIsLimitedTo255Utf8Bytes() {
        assertTrue("a".repeat(255).isValidNewFileName)
        assertFalse("a".repeat(256).isValidNewFileName)
        // Existing long names elsewhere (e.g. on a server) still parse.
        assertNotNull("a".repeat(256).asFileNameOrNull())
        assertTrue(("ä".repeat(127) + "a").isValidNewFileName)
        assertFalse("ä".repeat(128).isValidNewFileName)
    }
}
