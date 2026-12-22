/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.view.MenuItem
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ToolbarActionModeTest {
    @Test
    fun overlayModeStartsFinishesAndRoutesMenuAndBackCallbacks() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        activity.setTheme(R.style.Theme_MaterialFiles)
        val toolbar = Toolbar(activity)
        val content = FrameLayout(activity)
        val actionMode = OverlayToolbarActionMode(toolbar, content)
        val events = mutableListOf<String>()
        val callback = object : ToolbarActionMode.Callback {
            override fun onToolbarActionModeStarted(toolbarActionMode: ToolbarActionMode) {
                events += "started"
            }

            override fun onToolbarActionModeMenuItemClicked(
                toolbarActionMode: ToolbarActionMode,
                item: MenuItem
            ): Boolean {
                events += "menu:${item.itemId}"
                return true
            }

            override fun onToolbarActionModeFinished(toolbarActionMode: ToolbarActionMode) {
                events += "finished"
            }
        }

        assertFalse(toolbar.isVisible)
        actionMode.title = "Selected"
        actionMode.subtitle = "2 items"
        assertEquals("Selected", actionMode.title)
        assertEquals("2 items", actionMode.subtitle)

        actionMode.start(callback, animate = false)
        assertTrue(actionMode.isActive)
        assertTrue(actionMode.onBackPressedCallback.isEnabled)
        assertTrue(toolbar.isVisible)
        assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS, content.descendantFocusability)
        assertEquals(listOf("started"), events)

        toolbar.menu.add(0, 7, 0, "Action")
        assertTrue(toolbar.menu.performIdentifierAction(7, 0))
        assertEquals("menu:7", events.last())

        actionMode.onBackPressedCallback.handleOnBackPressed()
        // finish() fades the bar out asynchronously.
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        assertFalse(actionMode.isActive)
        assertFalse(actionMode.onBackPressedCallback.isEnabled)
        assertFalse(toolbar.isVisible)
        assertEquals(ViewGroup.FOCUS_BEFORE_DESCENDANTS, content.descendantFocusability)
        assertEquals(listOf("started", "menu:7", "finished"), events)
    }

    @Test
    fun repeatedFinishIsHarmlessAndNavigationFinishesTheMode() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        activity.setTheme(R.style.Theme_MaterialFiles)
        val toolbar = Toolbar(activity)
        val actionMode = OverlayToolbarActionMode(toolbar, FrameLayout(activity))
        var finishes = 0
        val callback = object : ToolbarActionMode.Callback {
            override fun onToolbarActionModeMenuItemClicked(
                toolbarActionMode: ToolbarActionMode,
                item: MenuItem
            ) = false

            override fun onToolbarActionModeFinished(toolbarActionMode: ToolbarActionMode) {
                finishes++
            }
        }

        actionMode.start(callback, animate = false)
        toolbar.setNavigationIcon(android.R.drawable.ic_media_previous)
        toolbar.setNavigationContentDescription("Back")
        (0 until toolbar.childCount).map { toolbar.getChildAt(it) }
            .first { it is android.widget.ImageButton && it.contentDescription == "Back" }.performClick()
        actionMode.finish()

        assertEquals(1, finishes)
        assertFalse(actionMode.isActive)
    }
}
