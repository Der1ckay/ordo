/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.os.Looper
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import me.zhanghai.android.files.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

@RunWith(RobolectricTestRunner::class)
class DropDownViewTest {
    private lateinit var controller: ActivityController<AppCompatActivity>
    private lateinit var dropDown: DropDownView

    @Before
    fun setUp() {
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles)
        val activity = controller.setup().get()
        dropDown = DropDownView(activity).apply { id = android.view.View.generateViewId() }
        val root = FrameLayout(activity)
        root.addView(dropDown, FrameLayout.LayoutParams(300, 48))
        activity.setContentView(root)
        dropDown.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(300, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(48, android.view.View.MeasureSpec.EXACTLY)
        )
        dropDown.layout(0, 0, 300, 48)
        shadowOf(Looper.getMainLooper()).idle()

        dropDown.setAdapter(
            ArrayAdapter(activity, android.R.layout.simple_list_item_1, listOf("one", "two", "three"))
        )
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun showAndDismissToggleIsShowing() {
        assertFalse(dropDown.isShowing)
        dropDown.show()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(dropDown.isShowing)

        dropDown.dismiss()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(dropDown.isShowing)
    }

    @Test
    fun itemClickListenerReceivesPosition() {
        var clicked = -1
        dropDown.setOnItemClickListener { _, _, position, _ -> clicked = position }
        dropDown.show()
        shadowOf(Looper.getMainLooper()).idle()

        val popupField = DropDownView::class.java.getDeclaredField("popup").apply { isAccessible = true }
        val popup = popupField.get(dropDown) as androidx.appcompat.widget.ListPopupWindow
        val listView = popup.listView
        assertTrue(listView != null && listView!!.count >= 2)
        listView!!.performItemClick(listView.getChildAt(1) ?: listView, 1, listView.getItemIdAtPosition(1))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, clicked)
    }

    @Test
    fun saveAndRestoreShowsPopupAgainAfterRecreationPath() {
        dropDown.show()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(dropDown.isShowing)

        val state = android.util.SparseArray<android.os.Parcelable>()
        dropDown.saveHierarchyState(state)
        dropDown.dismiss()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(dropDown.isShowing)

        dropDown.restoreHierarchyState(state)
        // DropDownView restores via doOnGlobalLayout, which is a one-shot pre-draw listener.
        dropDown.viewTreeObserver.dispatchOnPreDraw()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(dropDown.isShowing)
    }

    @Test
    fun detachFromWindowDismissesOpenPopup() {
        dropDown.show()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(dropDown.isShowing)

        (dropDown.parent as ViewGroup).removeView(dropDown)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(dropDown.isShowing)
    }
}
