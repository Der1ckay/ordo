/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.attribute.FileTime
import org.junit.Assert.assertEquals
import org.junit.Test

class FileTimeExtensionsTest {
    @Test fun epochIsUnixEpoch() {
        assertEquals(0L, FileTime::class.EPOCH.toMillis())
    }
}
