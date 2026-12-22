/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class RestoreDeleteBarTest {
    @Test
    fun buttonsDispatchActionsAndVisibilityAdjustsListParentPadding() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        activity.setTheme(R.style.Theme_MaterialFiles)
        val parent = FrameLayout(activity)
        val list = RecyclerView(activity)
        val bar = activity.layoutInflater.inflate(R.layout.restore_delete_bar_include, parent, false)
        parent.addView(list, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 100))
        parent.addView(bar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 100))
        activity.setContentView(parent)
        parent.measure(
            View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY)
        )
        parent.layout(0, 0, 480, 800)

        var restored = 0
        var deleted = 0
        bar.setUpRestoreDeleteBar(onRestore = { restored++ }, onDelete = { deleted++ })
        bar.findViewById<View>(R.id.restoreButton).performClick()
        bar.findViewById<View>(R.id.deletePermanentlyButton).performClick()
        assertEquals(1, restored)
        assertEquals(1, deleted)

        bar.showRestoreDeleteBar(true, list)
        parent.measure(
            View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY)
        )
        parent.layout(0, 0, 480, 800)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(bar.isShown)
        assertEquals(bar.height - bar.paddingBottom, parent.paddingBottom)

        bar.showRestoreDeleteBar(false, list)
        assertFalse(bar.isShown)
        assertEquals(0, parent.paddingBottom)
    }
}
