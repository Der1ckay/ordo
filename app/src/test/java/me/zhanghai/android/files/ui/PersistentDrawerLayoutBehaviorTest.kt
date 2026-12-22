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
class PersistentDrawerLayoutBehaviorTest {
    @Test
    fun openLeftDrawerConsumesWidthAndMovesContentBesideIt() {
        val layout = PersistentDrawerLayout(RuntimeEnvironment.getApplication())
        val content = View(layout.context)
        val contentParams = PersistentDrawerLayout.LayoutParams(-1, -1).apply {
            setMargins(5, 6, 7, 8)
        }
        layout.addView(content, contentParams)
        val drawer = View(layout.context)
        val drawerParams = PersistentDrawerLayout.LayoutParams(100, 120, Gravity.LEFT).apply {
            setMargins(10, 11, 20, 12)
        }
        layout.addView(drawer, drawerParams)

        layout.openDrawer(drawer, animate = false)
        measureAndLayout(layout, 300, 240)

        assertTrue(layout.isDrawerOpen(Gravity.LEFT))
        assertEquals(View.VISIBLE, drawer.visibility)
        assertEquals(10, drawer.left)
        assertEquals(11, drawer.top)
        assertEquals(158, content.measuredWidth)
        assertEquals(135, content.left)
        assertEquals(6, content.top)

        layout.closeDrawer(Gravity.LEFT, animate = false)
        assertFalse(layout.isDrawerOpen(drawer))
        assertEquals(288, content.measuredWidth)
    }

    @Test
    fun startDrawerUsesTheRightEdgeInRtlAndCanToggle() {
        val layout = PersistentDrawerLayout(RuntimeEnvironment.getApplication()).apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val content = View(layout.context)
        layout.addView(content, PersistentDrawerLayout.LayoutParams(-1, -1))
        val drawer = View(layout.context)
        layout.addView(drawer, PersistentDrawerLayout.LayoutParams(90, 100, Gravity.START or Gravity.BOTTOM))

        layout.openDrawer(Gravity.START, animate = false)
        measureAndLayout(layout, 400, 300)

        assertEquals(310, drawer.left)
        assertEquals(200, drawer.top)
        assertEquals(310, content.measuredWidth)

        layout.toggleDrawer(Gravity.START)
        assertFalse(layout.isDrawerOpen(drawer))
        layout.computeScroll()
    }

    @Test
    fun contentReceivesInsetsRemainingAfterAnOpenDrawer() {
        val layout = PersistentDrawerLayout(RuntimeEnvironment.getApplication()).apply {
            fitsSystemWindows = true
        }
        val content = InsetRecordingView(layout.context)
        layout.addView(content, PersistentDrawerLayout.LayoutParams(-1, -1))
        val drawer = InsetRecordingView(layout.context)
        layout.addView(drawer, PersistentDrawerLayout.LayoutParams(30, 50, Gravity.LEFT))
        layout.openDrawer(drawer, animate = false)
        measureAndLayout(layout, 200, 200)
        @Suppress("DEPRECATION")
        val insets = WindowInsets.Builder().setSystemWindowInsets(Insets.of(40, 10, 20, 12)).build()

        val returned = layout.dispatchApplyWindowInsets(insets)

        assertEquals(40, drawer.insets!!.systemWindowInsetLeft)
        assertEquals(0, drawer.insets!!.systemWindowInsetRight)
        assertEquals(10, content.insets!!.systemWindowInsetLeft)
        assertEquals(20, content.insets!!.systemWindowInsetRight)
        assertTrue(returned.isConsumed)
    }

    @Test
    fun rejectsNonExactParentSpecsAndDuplicateDrawers() {
        val layout = PersistentDrawerLayout(RuntimeEnvironment.getApplication())
        expectFailure<IllegalArgumentException> { layout.measure(atMost(300), exactly(200)) }

        layout.addView(View(layout.context), PersistentDrawerLayout.LayoutParams(40, 40, Gravity.LEFT))
        layout.addView(View(layout.context), PersistentDrawerLayout.LayoutParams(50, 50, Gravity.LEFT))
        expectFailure<IllegalStateException> { layout.measure(exactly(300), exactly(200)) }
    }

    @Test
    fun nonAnimatedCloseHidesDrawerImmediately() {
        val layout = PersistentDrawerLayout(RuntimeEnvironment.getApplication())
        val content = View(layout.context)
        layout.addView(content, PersistentDrawerLayout.LayoutParams(-1, -1))
        val drawer = View(layout.context)
        layout.addView(drawer, PersistentDrawerLayout.LayoutParams(100, 120, Gravity.LEFT))
        layout.openDrawer(drawer, animate = false)
        measureAndLayout(layout, 300, 240)

        layout.closeDrawer(drawer, animate = false)

        assertEquals(View.INVISIBLE, drawer.visibility)
        assertEquals(-100, drawer.left)
        assertEquals(0, content.left)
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
