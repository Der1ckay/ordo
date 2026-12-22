/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.coil

import kotlin.random.Random
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FallbackReadTest {
    @Test
    fun aFileForTheNativeDecoderIsHeldOnceNotTwice() {
        // Bytes Android cannot decode: they go to the native decoder, and the source's buffered copy is let go (#411).
        val file = Random(3).nextBytes(300_000)
        val source = Buffer().write(file)

        assertArrayEquals(file, source.readForNativeDecode())
        assertEquals(0L, source.buffer.size)
    }
}
