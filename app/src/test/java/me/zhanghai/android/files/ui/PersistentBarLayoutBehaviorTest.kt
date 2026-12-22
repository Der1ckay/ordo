/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.graphics.Insets
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PersistentBarLayoutBehaviorTest {
    @Test
    fun shownTopBarConsumesHeightAndMovesContentBelowIt() {
        val layout = PersistentBarLayout(RuntimeEnvironment.getApplication())
        val content = View(layout.context)
        val contentParams = PersistentBarLayout.LayoutParams(-1, -1).apply {
            setMargins(5, 6, 7, 8)
        }
        layout.addView(content, contentParams)
        val bar = View(layout.context)
        val barParams = PersistentBarLayout.LayoutParams(100, 40, Gravity.TOP or Gravity.RIGHT).apply {
            setMargins(10, 11, 20, 12)
        }
        layout.addView(bar, barParams)

        layout.showBar(bar, animate = false)
        measureAndLayout(layout, 300, 240)

        assertTrue(layout.isBarShown(Gravity.TOP))
        assertEquals(180, bar.left)
        assertEquals(11, bar.top)
        assertEquals(163, content.measuredHeight)
        assertEquals(69, content.top)

        layout.hideBar(Gravity.TOP, animate = false)
        assertFalse(layout.isBarShown(bar))
        assertEquals(226, content.measuredHeight)
    }

    @Test
    fun bottomBarCentersHorizontallyAndToggleChangesShownState() {
        val layout = PersistentBarLayout(RuntimeEnvironment.getApplication())
        layout.addView(View(layout.context), PersistentBarLayout.LayoutParams(-1, -1))
        val bar = View(layout.context)
        val params = PersistentBarLayout.LayoutParams(80, 50, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            leftMargin = 6
            rightMargin = 2
        }
        layout.addView(bar, params)

        layout.showBar(Gravity.BOTTOM, animate = false)
        measureAndLayout(layout, 300, 200)

        assertEquals(150, bar.top)
        assertEquals(114, bar.left)
        assertTrue(layout.isBarShown(bar))
        layout.toggleBar(bar)
        assertFalse(layout.isBarShown(bar))
        layout.computeScroll()
    }

    @Test
    fun contentReceivesInsetsRemainingAfterShownBars() {
        val layout = PersistentBarLayout(RuntimeEnvironment.getApplication()).apply {
            fitsSystemWindows = true
        }
        val content = InsetRecordingView(layout.context)
        layout.addView(content, PersistentBarLayout.LayoutParams(-1, -1))
        val top = InsetRecordingView(layout.context)
        layout.addView(top, PersistentBarLayout.LayoutParams(50, 20, Gravity.TOP))
        val bottom = InsetRecordingView(layout.context)
        layout.addView(bottom, PersistentBarLayout.LayoutParams(50, 30, Gravity.BOTTOM))
        layout.showBar(top, animate = false)
        layout.showBar(bottom, animate = false)
        measureAndLayout(layout, 200, 200)
        @Suppress("DEPRECATION")
        val insets = WindowInsets.Builder().setSystemWindowInsets(Insets.of(4, 25, 6, 40)).build()

        layout.dispatchApplyWindowInsets(insets)

        assertEquals(25, top.insets!!.systemWindowInsetTop)
        assertEquals(0, top.insets!!.systemWindowInsetBottom)
        assertEquals(0, bottom.insets!!.systemWindowInsetTop)
        assertEquals(40, bottom.insets!!.systemWindowInsetBottom)
        assertEquals(5, content.insets!!.systemWindowInsetTop)
        assertEquals(10, content.insets!!.systemWindowInsetBottom)
    }

    @Test
    fun rejectsNonExactSpecsAndDuplicateBars() {
        val layout = PersistentBarLayout(RuntimeEnvironment.getApplication())
        expectFailure<IllegalArgumentException> { layout.measure(exactly(300), atMost(200)) }
        layout.addView(View(layout.context), PersistentBarLayout.LayoutParams(40, 20, Gravity.BOTTOM))
        layout.addView(View(layout.context), PersistentBarLayout.LayoutParams(40, 30, Gravity.BOTTOM))
        expectFailure<IllegalStateException> { layout.measure(exactly(300), exactly(200)) }
    }

    @Test
    fun nonAnimatedHideHidesBarImmediately() {
        val layout = PersistentBarLayout(RuntimeEnvironment.getApplication())
        val content = View(layout.context)
        layout.addView(content, PersistentBarLayout.LayoutParams(-1, -1))
        val bar = View(layout.context)
        layout.addView(bar, PersistentBarLayout.LayoutParams(100, 40, Gravity.TOP))
        layout.showBar(bar, animate = false)
        measureAndLayout(layout, 300, 240)

        layout.hideBar(bar, animate = false)

        assertEquals(View.INVISIBLE, bar.visibility)
        assertEquals(-40, bar.top)
        assertEquals(0, content.top)
    }

    private fun measureAndLayout(layout: View, width: Int, height: Int) {
        layout.measure(exactly(width), exactly(height))
        layout.layout(0, 0, width, height)
    }

    private inline fun <reified T : Throwable> expectFailure(block: () -> Unit) {
        try {
            block()
            fail("Expected ${T::class.java.simpleName}")
        } catch (throwable: Throwable) {
            assertTrue(throwable.toString(), throwable is T)
        }
    }

    private fun exactly(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
    private fun atMost(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.AT_MOST)

    private class InsetRecordingView(context: android.content.Context) : View(context) {
        var insets: WindowInsets? = null

        override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
            this.insets = insets
            return insets
        }
    }
}
