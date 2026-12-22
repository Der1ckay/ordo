/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class MaxWidthFrameLayoutBehaviorTest {
    @Test
    fun maxWidthAttributeCapsTabletButNotPhoneMeasureSpecs() {
        val attributes = Robolectric.buildAttributeSet()
            .addAttribute(android.R.attr.maxWidth, "840px")
            .build()
        val layout = MaxWidthFrameLayout(RuntimeEnvironment.getApplication(), attributes)

        layout.measure(exactly(1200), exactly(200))
        assertEquals(840, layout.measuredWidth)

        layout.measure(exactly(412), exactly(200))
        assertEquals(412, layout.measuredWidth)
    }

    @Test
    fun absentMaximumLeavesAtMostSpecAndChildSizeIntact() {
        val layout = MaxWidthFrameLayout(RuntimeEnvironment.getApplication())
        layout.addView(View(layout.context), android.widget.FrameLayout.LayoutParams(275, 40))

        layout.measure(atMost(600), exactly(100))

        assertEquals(275, layout.measuredWidth)
    }

    private fun exactly(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
    private fun atMost(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.AT_MOST)
}
