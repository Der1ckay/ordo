/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.view.ContextThemeWrapper
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class AspectRatioFrameLayoutBehaviorTest {
    private val context
        get() = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MaterialFiles)

    @Test
    fun exactWidthDeterminesHeightAndRespectsMinimumHeight() {
        val view = AspectRatioFrameLayout(context).apply {
            ratio = 2f
            minimumHeight = 140
            addView(View(context), FrameLayout.LayoutParams(20, 20))
        }

        view.measure(exactly(400), atMost(1000))
        assertEquals(400, view.measuredWidth)
        assertEquals(200, view.measuredHeight)

        view.measure(exactly(200), atMost(1000))
        assertEquals(140, view.measuredHeight)
    }

    @Test
    fun flexibleWidthIsCalculatedFromHeightAndRespectsMinimumWidth() {
        val view = AspectRatioFrameLayout(context).apply {
            setRatio(width = 3f, height = 2f)
            minimumWidth = 500
        }

        view.measure(atMost(1000), exactly(200))
        assertEquals(500, view.measuredWidth)
        assertEquals(200, view.measuredHeight)
    }

    @Test
    fun nonPositiveRatioLeavesBothMeasureSpecsAlone() {
        val view = AspectRatioFrameLayout(context).apply { ratio = 0f }

        view.measure(exactly(321), exactly(123))

        assertEquals(321, view.measuredWidth)
        assertEquals(123, view.measuredHeight)
    }

    private fun exactly(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
    private fun atMost(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.AT_MOST)
}
