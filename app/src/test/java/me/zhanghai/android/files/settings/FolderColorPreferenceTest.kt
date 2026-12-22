/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.view.ContextThemeWrapper
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.FolderColor
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FolderColorPreferenceTest {
    private lateinit var context: ContextThemeWrapper
    private lateinit var activity: androidx.appcompat.app.AppCompatActivity

    @Before
    fun setUp() {
        useRobolectricApplication()
        val controller = Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity::class.java)
            .also { it.get().setTheme(R.style.Theme_MaterialFiles) }
        activity = controller.setup().get()
        context = ContextThemeWrapper(activity, R.style.Theme_MaterialFiles)
    }

    @Test
    fun swatchesShowAllColorsAndClickingOneUpdatesSelectionAndReportsValue() {
        val row = SwatchRowsLayout(context)
        var chosen: FolderColor? = null
        bindFolderColorSwatches(row, FolderColor.RED, perFolder = false) { chosen = it }

        assertEquals(FolderColor.entries.size, row.childCount)
        assertTrue(row.getChildAt(FolderColor.entries.indexOf(FolderColor.RED)).isSelected)
        assertEquals(
            context.getString(R.string.folder_color_description, context.getString(FolderColor.RED.labelRes)),
            row.getChildAt(FolderColor.entries.indexOf(FolderColor.RED)).contentDescription
        )

        val blue = row.getChildAt(FolderColor.entries.indexOf(FolderColor.BLUE))
        blue.performClick()
        assertEquals(FolderColor.BLUE, chosen)
        assertTrue(blue.isSelected)
        assertFalse(row.getChildAt(FolderColor.entries.indexOf(FolderColor.RED)).isSelected)
    }

    @Test
    fun perFolderThemeChoiceUsesDefaultLabelAndDisabledRowsCannotBeChosen() {
        val row = SwatchRowsLayout(context)
        var chosen: FolderColor? = null
        bindFolderColorSwatches(row, FolderColor.THEME, perFolder = true, enabled = false) { chosen = it }

        val theme = row.getChildAt(FolderColor.entries.indexOf(FolderColor.THEME)) as FrameLayout
        assertEquals(
            context.getString(
                R.string.folder_color_description,
                context.getString(R.string.folder_color_default)
            ),
            theme.contentDescription
        )
        assertTrue(theme.isSelected)
        assertFalse(theme.isEnabled)
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, theme.getChildAt(0).importantForAccessibility)
        touch(theme)
        assertNull(chosen)

        // The same touch on an enabled row does choose: the disabled state, not the helper, blocked it.
        val enabledRow = SwatchRowsLayout(context)
        bindFolderColorSwatches(enabledRow, FolderColor.THEME, perFolder = true, enabled = true) { chosen = it }
        touch(enabledRow.getChildAt(FolderColor.entries.indexOf(FolderColor.THEME)))
        assertEquals(FolderColor.THEME, chosen)
    }

    // View.performClick ignores the enabled state; a real touch does not. The click of a touch is posted to the view,
    // so the row must sit in a window.
    private fun touch(view: View) {
        activity.setContentView(view.parent as android.view.ViewGroup)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val now = android.os.SystemClock.uptimeMillis()
        for (action in intArrayOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) {
            val event = android.view.MotionEvent.obtain(now, now, action, 1f, 1f, 0)
            view.dispatchTouchEvent(event)
            event.recycle()
        }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }
}
