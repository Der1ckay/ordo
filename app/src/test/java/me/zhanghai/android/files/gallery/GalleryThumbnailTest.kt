/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.gallery

import android.app.Application
import android.graphics.drawable.ColorDrawable
import android.view.ContextThemeWrapper
import coil.Coil
import coil.ImageLoader
import coil.request.ErrorResult
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import coil.request.CachePolicy
import java.io.File
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.idleMainUntil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class GalleryThumbnailTest {
    private val context by lazy {
        ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MaterialFiles_Material3)
    }

    @Before
    fun setImageLoader() {
        Coil.setImageLoader(
            ImageLoader.Builder(RuntimeEnvironment.getApplication())
                .allowHardware(false)
                .build()
        )
    }

    @Test
    fun loadingAndErrorDrawablesAreDistinct() {
        val loading = galleryThumbnailLoadingDrawable(context)
        val failed = galleryThumbnailErrorDrawable(context)
        assertTrue(loading is ColorDrawable)
        assertTrue(failed is GalleryThumbnailErrorDrawable)
        assertEquals((loading as ColorDrawable).color, galleryThumbnailSurfaceColor(context))
        assertFalse(loading === failed)
    }

    @Test
    fun errorDrawableCentresTheBrokenImageGlyph() {
        val drawable = galleryThumbnailErrorDrawable(context) as GalleryThumbnailErrorDrawable
        drawable.setBounds(0, 0, 200, 200)
        val glyph = drawable.glyph.bounds
        assertEquals(100, glyph.centerX())
        assertEquals(100, glyph.centerY())
        assertTrue(glyph.width() in 1..200)
    }

    @Test
    fun missingFileEndsInAnErrorResultWithTheErrorDrawable() {
        // Robolectric's BitmapFactory decodes any bytes, so a corrupt file cannot fail here; a missing file does.
        val file = File("/nonexistent/gallery-missing.jpg")
        val error = galleryThumbnailErrorDrawable(context)
        val request = ImageRequest.Builder(context)
            .data(file)
            .size(64, 64)
            .error(error)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .diskCachePolicy(CachePolicy.DISABLED)
            .build()
        val result = GlobalScope.async(Dispatchers.Default) { Coil.imageLoader(context).execute(request) }
        idleMainUntil { result.isCompleted }
        val errorResult = runBlocking { result.await() } as ErrorResult
        assertTrue(errorResult.drawable === error)
    }

    @Test
    fun unavailableDescriptionIsLocalised() {
        assertEquals(
            context.getString(R.string.gallery_thumbnail_unavailable),
            galleryThumbnailUnavailableDescription(context)
        )
        assertTrue(galleryThumbnailUnavailableDescription(context).isNotBlank())
        assertEquals(
            "Photo, ${galleryThumbnailUnavailableDescription(context)}",
            galleryThumbnailUnavailableContentDescription(context, "Photo")
        )
    }
}
