/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.os.Environment
import android.widget.TextView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.compat.ListFormatterCompat
import me.zhanghai.android.files.navigation.StandardDirectorySettings
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class StandardDirectoriesPreferenceTest {
    private var controller: ActivityController<PreferenceScreenHostActivity>? = null

    private val activity: PreferenceScreenHostActivity
        get() = controller!!.get()

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
    }

    private fun launch(): StandardDirectoriesPreference {
        controller?.pause()?.stop()?.destroy()
        useRobolectricApplication()
        // Settings is a process singleton that keeps values of earlier tests.
        Settings.STANDARD_DIRECTORY_SETTINGS.putValue(emptyList())
        RuntimeEnvironment.getApplication().defaultPrefs().edit().remove(SETTINGS_KEY).commit()
        controller = launchPreferenceScreen(R.xml.settings_storage)
        return hostOf(controller!!).preferenceScreen.getPreference(1) as StandardDirectoriesPreference
    }

    @Test
    fun summaryListsTheEnabledStandardFolders() {
        val preference = launch()
        val expected = ListFormatterCompat.format(enabledDefaultTitles())
        assertEquals(expected, preference.summary.toString())
        assertFalse(preference.summary.toString().contains("Alarms"))
        assertFalse(preference.summary.toString().contains("Documents"))
        assertFalse(preference.summary.toString().contains("WeChat"))
    }

    @Test
    fun customAndLongTitlesReplaceTheDefaultAndNoneEnabledRestoresTheEmptyText() {
        val preference = launch()
        Settings.STANDARD_DIRECTORY_SETTINGS.putValue(
            listOf(StandardDirectorySettings(Environment.DIRECTORY_DCIM, "My Photos", true))
        )
        idleMain()
        assertTrue(preference.summary.toString().contains("My Photos"))
        assertFalse(preference.summary.toString().contains("DCIM"))
        assertTrue(preference.summary.toString().contains("Downloads"))

        val longTitle = "T".repeat(220)
        Settings.STANDARD_DIRECTORY_SETTINGS.putValue(
            listOf(StandardDirectorySettings(Environment.DIRECTORY_DCIM, longTitle, true))
        )
        idleMain()
        assertTrue(preference.summary.toString().contains(longTitle))
        val summary = bindPreference(activity, preference).findViewById(android.R.id.summary) as TextView
        assertEquals("END", TextView::class.java.getMethod("getEllipsize").invoke(summary).toString())
        assertTrue(summary.isSingleLine)

        Settings.STANDARD_DIRECTORY_SETTINGS.putValue(
            listOf(
                Environment.DIRECTORY_DCIM,
                Environment.DIRECTORY_DOWNLOADS,
                Environment.DIRECTORY_MOVIES,
                Environment.DIRECTORY_MUSIC,
                Environment.DIRECTORY_PICTURES
            ).map { StandardDirectorySettings(it, null, false) }
        )
        idleMain()
        assertEquals(
            activity.getString(R.string.settings_standard_directories_summary_empty),
            preference.summary.toString()
        )
    }

    @Test
    fun detachStopsUpdatesUntilThePreferenceIsAttachedAgain() {
        val preference = launch()
        val screen = hostOf(controller!!).preferenceScreen
        val before = preference.summary.toString()
        screen.removePreference(preference)

        Settings.STANDARD_DIRECTORY_SETTINGS.putValue(
            listOf(StandardDirectorySettings(Environment.DIRECTORY_DCIM, "Detached", true))
        )
        idleMain()
        assertEquals(before, preference.summary.toString())

        screen.addPreference(preference)
        idleMain()
        assertTrue(preference.summary.toString().contains("Detached"))
    }

    @Test
    fun clickOpensTheStandardDirectoryList() {
        val preference = launch()
        preference.performClick()
        idleMain()
        val started = shadowOf(activity).nextStartedActivity
        assertEquals(
            StandardDirectoryListActivity::class.java.name,
            started.component!!.className
        )
    }

    @Test
    fun rotationAndProcessDeathKeepTheSummary() {
        val preference = launch()
        Settings.STANDARD_DIRECTORY_SETTINGS.putValue(
            listOf(StandardDirectorySettings(Environment.DIRECTORY_DCIM, "Kept photos", true))
        )
        idleMain()
        val expected = preference.summary.toString()

        controller!!.rotate()
        val rotated = hostOf(controller!!).preferenceScreen.getPreference(1) as StandardDirectoriesPreference
        assertEquals(expected, rotated.summary.toString())

        controller = relaunchFromSavedState(controller!!)
        val restored = hostOf(controller!!).preferenceScreen.getPreference(1) as StandardDirectoriesPreference
        assertEquals(expected, restored.summary.toString())
    }

    @Test
    fun allConstructorsAreNotPersistent() {
        launch()
        listOf(
            StandardDirectoriesPreference(activity),
            StandardDirectoriesPreference(activity, null),
            StandardDirectoriesPreference(activity, null, 0),
            StandardDirectoriesPreference(activity, null, 0, 0)
        ).forEach { preference ->
            assertFalse(preference.isPersistent)
        }
    }

    private fun enabledDefaultTitles(): List<String> = listOf(
        R.string.navigation_standard_directory_dcim,
        R.string.navigation_standard_directory_downloads,
        R.string.navigation_standard_directory_movies,
        R.string.navigation_standard_directory_music,
        R.string.navigation_standard_directory_pictures
    ).map { activity.getString(it) }

    companion object {
        private const val SETTINGS_KEY = "key_standard_directories"
    }
}
