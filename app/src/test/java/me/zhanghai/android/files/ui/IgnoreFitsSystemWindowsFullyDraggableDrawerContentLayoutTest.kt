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
import androidx.drawerlayout.widget.DrawerLayout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class IgnoreFitsSystemWindowsFullyDraggableDrawerContentLayoutTest {
    @Test
    fun contentReturnsWindowInsetsUnchanged() {
        val content = IgnoreFitsSystemWindowsFullyDraggableDrawerContentLayout(
            RuntimeEnvironment.getApplication()
        )
        @Suppress("DEPRECATION")
        val insets = WindowInsets.Builder().setSystemWindowInsets(Insets.of(4, 8, 12, 16)).build()

        assertSame(insets, content.onApplyWindowInsets(insets))
    }

    @Test
    fun fullyDraggedDrawerIsSettledWithoutWaitingForANonexistentAnimation() {
        val context = RuntimeEnvironment.getApplication()
        val drawerLayout = DrawerLayout(context)
        val content = IgnoreFitsSystemWindowsFullyDraggableDrawerContentLayout(context)
        drawerLayout.addView(content, DrawerLayout.LayoutParams(-1, -1))
        val drawer = View(context)
        drawerLayout.addView(drawer, DrawerLayout.LayoutParams(100, -1, Gravity.LEFT))
        drawerLayout.measure(exactly(400), exactly(300))
        drawerLayout.layout(0, 0, 400, 300)

        // Reproduce the end of a full drag: geometry is open, but DrawerLayout has not updated its state yet.
        drawer.layout(0, 0, 100, 300)
        assertFalse(drawerLayout.isDrawerOpen(drawer))
        content.smoothOpenDrawer(Gravity.LEFT)
        assertTrue(drawerLayout.isDrawerOpen(drawer))

        // And the inverse full drag to the closed edge.
        drawer.layout(-100, 0, 0, 300)
        content.smoothCloseDrawer(Gravity.LEFT)
        assertFalse(drawerLayout.isDrawerOpen(drawer))
    }

    private fun exactly(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
}
