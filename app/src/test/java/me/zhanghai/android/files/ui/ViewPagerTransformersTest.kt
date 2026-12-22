/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ViewPagerTransformersTest {
    private fun page(): View =
        View(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 200, 400)
        }

    @Test
    fun depthTransformerCoversOffscreenLeftCenterRightAndIncomingPage() {
        val view = page()

        DepthPageTransformer.transformPage(view, -2f)
        assertEquals(0f, view.alpha)

        DepthPageTransformer.transformPage(view, -0.5f)
        assertEquals(1f, view.alpha)
        assertEquals(0f, view.translationX)
        assertEquals(1f, view.scaleX)

        DepthPageTransformer.transformPage(view, 0.5f)
        assertEquals(0.5f, view.alpha, 0.001f)
        assertEquals(-100f, view.translationX, 0.001f)
        assertEquals(-1f, view.translationZ)
        assertEquals(0.875f, view.scaleX, 0.001f)
        assertEquals(0.875f, view.scaleY, 0.001f)

        DepthPageTransformer.transformPage(view, 2f)
        assertEquals(0f, view.alpha)
    }

    @Test
    fun zoomOutTransformerScalesAndFadesWithinRange() {
        val view = page()

        ZoomOutPageTransformer.transformPage(view, -2f)
        assertEquals(0f, view.alpha)

        ZoomOutPageTransformer.transformPage(view, 0f)
        assertEquals(1f, view.scaleX)
        assertEquals(1f, view.alpha, 0.001f)

        ZoomOutPageTransformer.transformPage(view, 0.5f)
        assertEquals(0.85f, view.scaleX, 0.001f)
        assertEquals(0.85f, view.scaleY, 0.001f)
        assertEquals(0.5f, view.alpha, 0.001f)
        assertEquals(30f, view.translationX, 0.001f)

        ZoomOutPageTransformer.transformPage(view, -0.5f)
        // 200x400 page: horzMargin 15 - vertMargin/2 15
        assertEquals(0f, view.translationX, 0.001f)

        ZoomOutPageTransformer.transformPage(view, 2f)
        assertEquals(0f, view.alpha)
    }
}
