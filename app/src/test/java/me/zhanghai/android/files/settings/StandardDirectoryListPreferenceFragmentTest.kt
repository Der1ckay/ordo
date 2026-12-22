/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import androidx.preference.SwitchPreferenceCompat
import me.zhanghai.android.files.navigation.StandardDirectoriesLiveData
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.valueCompat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController

@RunWith(RobolectricTestRunner::class)
class StandardDirectoryListPreferenceFragmentTest {
    private lateinit var controller: ActivityController<StandardDirectoryListActivity>
    private val activity: StandardDirectoryListActivity
        get() = controller.get()

    @Before
    fun setUp() {
        useRobolectricApplication()
        Settings.STANDARD_DIRECTORY_SETTINGS.putValue(emptyList())
        controller = Robolectric.buildActivity(StandardDirectoryListActivity::class.java).setup()
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        Settings.STANDARD_DIRECTORY_SETTINGS.putValue(emptyList())
    }

    @Test
    fun listsEveryCurrentStandardDirectoryAndReflectsItsEnabledState() {
        val fragment = preferenceFragment()
        val directories = StandardDirectoriesLiveData.valueCompat

        assertEquals(directories.map { it.key }, fragment.preferenceScreen.keys())
        directories.forEach { directory ->
            val row = fragment.preferenceScreen.findPreference<SwitchPreferenceCompat>(directory.key)!!
            assertEquals(directory.getTitle(activity), row.title)
            assertEquals(directory.isEnabled, row.isChecked)
            assertNotNull(row.summary)
        }
    }

    @Test
    fun togglingAnUnconfiguredDirectorySavesItsNewState() {
        val fragment = preferenceFragment()
        val directory = StandardDirectoriesLiveData.valueCompat.first()
        val row = fragment.preferenceScreen.findPreference<SwitchPreferenceCompat>(directory.key)!!
        row.isChecked = !directory.isEnabled

        assertTrue(fragment.onPreferenceClick(row))
        val setting = Settings.STANDARD_DIRECTORY_SETTINGS.valueCompat.single()
        assertEquals(directory.key, setting.id)
        assertEquals(!directory.isEnabled, setting.isEnabled)
        assertSame(row, fragment.preferenceScreen.findPreference<SwitchPreferenceCompat>(directory.key))
        assertEquals(!directory.isEnabled, row.isChecked)

        row.isChecked = directory.isEnabled
        assertTrue(fragment.onPreferenceClick(row))
        assertEquals(directory.isEnabled, Settings.STANDARD_DIRECTORY_SETTINGS.valueCompat.single().isEnabled)
        assertSame(row, fragment.preferenceScreen.findPreference<SwitchPreferenceCompat>(directory.key))
    }

    private fun preferenceFragment(): StandardDirectoryListPreferenceFragment =
        activity.supportFragmentManager.fragments.single { it is StandardDirectoryListFragment }
            .childFragmentManager.fragments.single() as StandardDirectoryListPreferenceFragment

    private fun androidx.preference.PreferenceGroup.keys(): List<String> =
        (0 until preferenceCount).map { getPreference(it).key }
}
