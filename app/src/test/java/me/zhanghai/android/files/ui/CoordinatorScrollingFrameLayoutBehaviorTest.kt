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
import androidx.recyclerview.widget.RecyclerView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class CoordinatorScrollingFrameLayoutBehaviorTest {
    @Test
    fun insetsEveryOverlayExceptTheScrollingChild() {
        val layout = CoordinatorScrollingFrameLayout(RuntimeEnvironment.getApplication())
        val container = FrameLayout(layout.context)
        val list = RecyclerView(layout.context)
        container.addView(list, FrameLayout.LayoutParams(-1, -1))
        layout.addView(container, FrameLayout.LayoutParams(-1, -1))
        val overlay = View(layout.context)
        layout.addView(overlay, FrameLayout.LayoutParams(30, 30))

        layout.onApplyWindowInsets(insets(7, 0, 9, 22))
        layout.measure(exactly(320), exactly(480))

        assertEquals(7, layout.paddingLeft)
        assertEquals(9, layout.paddingRight)
        assertFalse(list.clipToPadding)
        assertEquals(0, (container.layoutParams as FrameLayout.LayoutParams).bottomMargin)
        assertEquals(22, (overlay.layoutParams as FrameLayout.LayoutParams).bottomMargin)
        assertTrue(layout.getBehavior() is com.google.android.material.appbar.AppBarLayout.ScrollingViewBehavior)
    }

    @Suppress("DEPRECATION")
    private fun insets(left: Int, top: Int, right: Int, bottom: Int) =
        WindowInsets.Builder().setSystemWindowInsets(Insets.of(left, top, right, bottom)).build()

    private fun exactly(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
}
