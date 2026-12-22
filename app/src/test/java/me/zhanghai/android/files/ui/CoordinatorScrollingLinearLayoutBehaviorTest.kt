/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.graphics.Insets
import android.graphics.Rect
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.recyclerview.widget.RecyclerView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class CoordinatorScrollingLinearLayoutBehaviorTest {
    @Test
    fun appliesSideInsetsAndBottomMarginToNonScrollingFooter() {
        val layout = CoordinatorScrollingLinearLayout(RuntimeEnvironment.getApplication())
        val body = View(layout.context)
        layout.addView(body, LinearLayout.LayoutParams(-1, 100))
        val footer = View(layout.context)
        layout.addView(footer, LinearLayout.LayoutParams(-1, 40))

        layout.onApplyWindowInsets(insets(12, 3, 18, 30))
        layout.measure(exactly(300), exactly(300))

        assertEquals(12, layout.paddingLeft)
        assertEquals(18, layout.paddingRight)
        assertEquals(30, (footer.layoutParams as LinearLayout.LayoutParams).bottomMargin)
        assertTrue(layout.fitsSystemWindows)
        assertTrue(layout.getBehavior() is com.google.android.material.appbar.AppBarLayout.ScrollingViewBehavior)
    }

    @Test
    fun findsNestedScrollingViewAndLetsItDrawIntoInsetPadding() {
        val layout = CoordinatorScrollingLinearLayout(RuntimeEnvironment.getApplication())
        val container = FrameLayout(layout.context)
        val list = RecyclerView(layout.context).apply { setPadding(1, 2, 3, 4) }
        container.addView(list, FrameLayout.LayoutParams(-1, 100))
        layout.addView(container, LinearLayout.LayoutParams(-1, 100))

        layout.onApplyWindowInsets(insets(0, 0, 0, 24))
        layout.measure(exactly(300), exactly(300))

        assertFalse(list.clipToPadding)
        assertEquals(0, (container.layoutParams as LinearLayout.LayoutParams).bottomMargin)
    }

    @Suppress("DEPRECATION")
    private fun insets(left: Int, top: Int, right: Int, bottom: Int) =
        WindowInsets.Builder().setSystemWindowInsets(Insets.of(left, top, right, bottom)).build()

    private fun exactly(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
}
