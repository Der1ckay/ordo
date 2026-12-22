/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.AccessMode
import org.junit.Assert.*
import org.junit.Test

class AccessModesTest {
    @Test fun parsesEveryFlagAndEmptyArray() {
        val modes = arrayOf(AccessMode.READ, AccessMode.WRITE, AccessMode.EXECUTE).toAccessModes()
        assertTrue(modes.read && modes.write && modes.execute)
        val empty = emptyArray<AccessMode>().toAccessModes()
        assertFalse(empty.read || empty.write || empty.execute)
    }
}
