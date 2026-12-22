/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import android.app.Application
import coil.size.Precision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * The viewer and the editor render recipes on this decode. Its edge is a cap: with an exact size Coil's
 * BitmapFactoryDecoder upscales a small picture to it (800 × 600 became 2048 × 1536, every render step five times
 * the work). Only the request is checked; executing it would wait on Robolectric's paused main looper.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class RecipeSourceDecodeTest {
    @Test
    fun maxEdgeNeverUpscales() {
        val request = pictureDecodeRequest(RuntimeEnvironment.getApplication(), File("picture.jpg"), 2048)
        assertEquals(Precision.INEXACT, request.precision)
    }

    /** An explicit key keeps Coil's FileKeyer (File.lastModified, a disk read) off the main thread. */
    @Test
    fun hasExplicitMemoryCacheKey() {
        val request = pictureDecodeRequest(RuntimeEnvironment.getApplication(), File("picture.jpg"), 2048)
        assertNotNull(request.memoryCacheKey)
    }
}
