/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import me.zhanghai.android.files.R
import me.zhanghai.android.files.launcher.BuiltInApp
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LauncherIconsPreferenceFragmentTest {
    @Before
    fun setUp() = useRobolectricApplication()

    @Test
    fun codeBuiltLauncherRowsListHomeAndEveryAvailableIconUnderTheColorHeading() {
        val context = RuntimeEnvironment.getApplication()
        val nodes = LauncherIconsPreferenceFragment.searchNodes(context)
        val colors = nodes.first()

        assertTrue(colors.isGroup)
        assertEquals(context.getString(R.string.launcher_colors_title), colors.title)
        assertEquals(
            listOf(
                context.getString(R.string.app_name)
            ) + BuiltInApp.available.map { context.getString(it.labelRes) },
            colors.children.map { it.title }
        )
        assertEquals(
            listOf(
                "launcher_color_home"
            ) + BuiltInApp.available.map { "launcher_color_${it.aliasPrefix!!.substringAfterLast('.').lowercase()}" },
            colors.children.map { it.key }
        )
    }

    @Test
    fun appsWithoutIconsAppearAsAComingSoonRowWithoutSwitchableColorEntries() {
        val context = RuntimeEnvironment.getApplication()
        val soon = LauncherIconsPreferenceFragment.searchNodes(context).single { it.key == "launcher_soon" }

        assertFalse(soon.isGroup)
        assertEquals(context.getString(R.string.launcher_soon_title), soon.title)
        assertEquals(listOf(context.getString(R.string.launcher_coming_soon)), soon.summaries)
        assertEquals(0, soon.children.size)
    }
}
