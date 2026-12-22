/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.LinkOption
import org.junit.Assert.*
import org.junit.Test

class LinkOptionsTest {
    @Test fun noFollowLinksRoundTrips() {
        assertArrayEquals(arrayOf(LinkOption.NOFOLLOW_LINKS), LinkOptions(true).toArray())
        assertTrue(arrayOf(LinkOption.NOFOLLOW_LINKS).toLinkOptions().noFollowLinks)
        assertTrue(LinkOptions(false).toArray().isEmpty())
    }
}
