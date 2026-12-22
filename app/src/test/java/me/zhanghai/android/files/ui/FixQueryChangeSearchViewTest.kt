/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FixQueryChangeSearchViewTest {
    @Test
    fun layoutSearchViewUsesAvailableWidthAndQueryCallbacksKeepTheirValues() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        activity.setTheme(R.style.Theme_MaterialFiles)
        val searchView = FixQueryChangeSearchView(activity)
        val changes = mutableListOf<String>()
        val submissions = mutableListOf<String>()
        searchView.setOnQueryTextListener(object : androidx.appcompat.widget.SearchView.OnQueryTextListener {
            override fun onQueryTextChange(newText: String): Boolean {
                changes += newText
                return false
            }

            override fun onQueryTextSubmit(query: String): Boolean {
                submissions += query
                return true
            }
        })

        assertEquals(Int.MAX_VALUE, searchView.maxWidth)
        val editFrame = searchView.findViewById<View>(androidx.appcompat.R.id.search_edit_frame)
        val frameMargins = editFrame.layoutParams as ViewGroup.MarginLayoutParams
        assertEquals(0, frameMargins.leftMargin)
        assertEquals(0, frameMargins.rightMargin)
        val sourceText = searchView.findViewById<View>(androidx.appcompat.R.id.search_src_text)
        assertEquals(0, sourceText.paddingStart)
        assertEquals(0, sourceText.paddingEnd)
        val closeButton = searchView.findViewById<View>(androidx.appcompat.R.id.search_close_btn)
        assertTrue(closeButton.paddingStart > 0)
        assertTrue(closeButton.paddingEnd > 0)
        assertTrue(closeButton.background != null)
        assertFalse(searchView.shouldIgnoreQueryChange)
        searchView.setQuery("invoice", false)
        searchView.setQuery("invoice", true)

        assertEquals(listOf("invoice"), changes)
        assertEquals(listOf("invoice"), submissions)
    }

    @Test
    fun iconificationAndActionViewTransitionsAlwaysClearTheIgnoreGuard() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        activity.setTheme(R.style.Theme_MaterialFiles)
        val searchView = FixQueryChangeSearchView(activity)

        searchView.setIconified(false)
        assertFalse(searchView.shouldIgnoreQueryChange)
        searchView.onActionViewExpanded()
        assertFalse(searchView.shouldIgnoreQueryChange)
        searchView.onActionViewCollapsed()
        assertFalse(searchView.shouldIgnoreQueryChange)
        searchView.setIconified(true)
        assertTrue(searchView.isIconified)
        assertFalse(searchView.shouldIgnoreQueryChange)
    }
}
