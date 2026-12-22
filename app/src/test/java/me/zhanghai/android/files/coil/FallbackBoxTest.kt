/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.coil

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class FallbackBoxTest {
    @Test
    fun aSmallPictureIsNeverScaledUp() {
        assertEquals(1200 to 900, fallbackBox(4096, 4096, 1200, 900))
    }

    @Test
    fun aLargePictureKeepsTheRequestedBox() {
        assertEquals(4096 to 4096, fallbackBox(4096, 4096, 8000, 6000))
        assertEquals(300 to 300, fallbackBox(300, 300, 1200, 900))
    }

    @Test
    fun anUnknownSizeKeepsTheBox() {
        assertEquals(4096 to 4096, fallbackBox(4096, 4096, 0, 0))
    }

    @Test(expected = IOException::class)
    fun aPictureClaimingHundredsOfMegapixelsIsRefused() {
        fallbackBox(4096, 4096, 22000, 22000)
    }
}
