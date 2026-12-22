/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.graphics.drawable.RippleDrawable
import android.view.ContextThemeWrapper
import com.google.android.material.tabs.TabLayout
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class TabPillTest {
    @Test
    fun applyPillColorsSetsSelectedColorsAndPillRippleOnEachTab() {
        val context = ContextThemeWrapper(
            RuntimeEnvironment.getApplication(),
            R.style.Theme_MaterialFiles_Material3
        )
        val tabs = TabLayout(context)
        tabs.addTab(tabs.newTab().setText("Tracks"))
        tabs.addTab(tabs.newTab().setText("Albums"))
        tabs.addTab(tabs.newTab().setText("x".repeat(80)))

        tabs.applyPillColors()

        assertNotNull(tabs.tabTextColors)
        assertNotNull(tabs.tabIconTint)
        assertEquals(3, tabs.tabCount)
        for (index in 0 until tabs.tabCount) {
            val background = tabs.getTabAt(index)!!.view.background
            assertTrue("tab $index should use a pill-masked ripple", background is RippleDrawable)
        }
    }

    @Test
    fun applyPillColorsWorksOnMaterial2FallbackTheme() {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MaterialFiles)
        val tabs = TabLayout(context)
        tabs.addTab(tabs.newTab().setText("A"))
        tabs.applyPillColors()
        assertTrue(tabs.getTabAt(0)!!.view.background is RippleDrawable)
        assertNotNull(tabs.tabTextColors)
    }
}
