/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.view.Gravity
import android.view.View
import android.os.Parcelable
import android.util.SparseArray
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class DrawerLayoutOnBackPressedCallbackTest {
    @Test
    fun callbackTracksDrawerVisibilityAndBackClosesIt() {
        val (layout, drawer) = drawerLayout()
        val callback = DrawerLayoutOnBackPressedCallback(layout)
        assertFalse(callback.isEnabled)

        layout.openDrawer(drawer, false)
        assertTrue(layout.isDrawerOpen(drawer))
        assertTrue(callback.isEnabled)

        callback.handleOnBackPressed()
        // Finish the animated close deterministically; the callback itself deliberately requests animation.
        layout.closeDrawer(drawer, false)
        assertFalse(layout.isDrawerVisible(drawer))
        assertFalse(callback.isEnabled)
    }

    @Test
    fun lockedOpenDrawerDoesNotEnableCallbackAfterOpenEvent() {
        val (layout, drawer) = drawerLayout()
        layout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_OPEN, GravityCompat.START)
        val callback = DrawerLayoutOnBackPressedCallback(layout)
        layout.openDrawer(drawer, false)

        assertTrue(layout.isDrawerVisible(drawer))
        assertFalse(callback.isEnabled)
    }

    @Test
    fun restoredOpenDrawerEnablesNewCallbackAfterProcessStateRestore() {
        val (original, drawer) = drawerLayout()
        original.openDrawer(drawer, false)
        val state = SparseArray<Parcelable>()
        original.saveHierarchyState(state)

        val (restored, restoredDrawer) = drawerLayout(measure = false)
        restored.restoreHierarchyState(state)
        restored.measure(exactly(400), exactly(300))
        restored.layout(0, 0, 400, 300)
        val callback = DrawerLayoutOnBackPressedCallback(restored)

        assertTrue(restored.isDrawerOpen(restoredDrawer))
        assertTrue(callback.isEnabled)
    }

    private fun drawerLayout(measure: Boolean = true): Pair<DrawerLayout, View> {
        val context = RuntimeEnvironment.getApplication()
        val layout = DrawerLayout(context).apply { id = 1 }
        layout.addView(View(context).apply { id = 2 }, DrawerLayout.LayoutParams(-1, -1))
        val drawer = View(context).apply { id = 3 }
        layout.addView(drawer, DrawerLayout.LayoutParams(120, -1, GravityCompat.START))
        if (measure) {
            layout.measure(exactly(400), exactly(300))
            layout.layout(0, 0, 400, 300)
        }
        return layout to drawer
    }

    private fun exactly(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
}
