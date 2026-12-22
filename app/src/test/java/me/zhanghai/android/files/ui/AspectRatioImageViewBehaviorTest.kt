/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.view.View
import androidx.appcompat.view.ContextThemeWrapper
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class AspectRatioImageViewBehaviorTest {
    private val context
        get() = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MaterialFiles)

    @Test
    fun exactWidthDeterminesHeightWithinImageBounds() {
        val view = AspectRatioImageView(context).apply {
            setRatio(width = 16f, height = 9f)
            minimumHeight = 100
            maxHeight = 180
        }

        view.measure(exactly(640), atMost(1000))
        assertEquals(640, view.measuredWidth)
        assertEquals(180, view.measuredHeight)

        view.maxHeight = 1000
        view.measure(exactly(320), atMost(1000))
        assertEquals(180, view.measuredHeight)
    }

    @Test
    fun flexibleWidthUsesHeightAndClampsToMaximumWidth() {
        val view = AspectRatioImageView(context).apply {
            ratio = 2f
            maxWidth = 350
        }

        view.measure(atMost(1000), exactly(240))

        assertEquals(350, view.measuredWidth)
        assertEquals(240, view.measuredHeight)
    }

    @Test
    fun zeroRatioUsesOriginalExactDimensions() {
        val view = AspectRatioImageView(context)

        view.measure(exactly(301), exactly(199))

        assertEquals(301, view.measuredWidth)
        assertEquals(199, view.measuredHeight)
    }

    private fun exactly(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
    private fun atMost(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.AT_MOST)
}
