/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import me.zhanghai.android.files.R
import me.zhanghai.android.files.launcher.BuiltInApp
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.getArgsOrNull
import me.zhanghai.android.files.util.valueCompat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

@RunWith(RobolectricTestRunner::class)
class SettingsFragmentTest {
    private lateinit var controller: ActivityController<SettingsActivity>
    private val activity: SettingsActivity
        get() = controller.get()

    @Before
    fun setUp() = useRobolectricApplication()

    @After
    fun tearDown() {
        if (::controller.isInitialized) controller.pause().stop().destroy()
    }

    @Test
    fun overviewListsItsSettingsSectionsAndStandaloneLinks() {
        launch(null)
        val screen = preferenceFragment().preferenceScreen
        val keys = screen.keysRecursively()
        SettingsActivity.SECTIONS.forEach { key ->
            assertTrue(screen.findPreference<Preference>("section_$key") is SettingsCategoryPreference)
        }

        assertEquals(
            SettingsActivity.SECTIONS.map { "section_$it" } +
                listOf("link_backup", "link_ftp_server", "link_rate", "link_share", "link_feedback", "link_vault", "link_legal",
                    "link_about"),
            keys.filter { it.startsWith("section_") || it.startsWith("link_") }
        )
        assertNull(screen.findPreference<Preference>("section_music"))
        assertNull(screen.findPreference<Preference>("section_video"))
    }

    @Test
    fun tappingOverviewSectionOpensItsSettingsPageWithTheSectionArgument() {
        launch(null)
        preferenceFragment().preferenceScreen.findPreference<Preference>("section_files")!!.performClick()

        val intent = shadowOf(activity).nextStartedActivity
        assertEquals(SettingsActivity::class.java.name, intent.component!!.className)
        assertEquals(
            SettingsActivity.SECTION_FILES,
            intent.extras!!.getArgsOrNull<SettingsActivity.Args>()!!.section
        )
    }

    @Test
    fun anUnknownSectionFallsBackToTheOverview() {
        launch("old_section_name")

        assertNull(activity.section)
        assertNotNull(preferenceFragment().preferenceScreen.findPreference<Preference>("section_appearance"))
    }

    @Test
    fun launcherSectionBuildsSwitchesColorsAndComingSoonRowsFromAvailableApps() {
        launch(SettingsActivity.SECTION_LAUNCHER_ICONS)
        val fragment = preferenceFragment() as LauncherIconsPreferenceFragment
        val screen = fragment.preferenceScreen

        BuiltInApp.available.forEach { app ->
            val preference = screen.findPreference<Preference>(
                "${LauncherIconsPreferenceFragment.KEY_PREFIX}${app.name.lowercase()}"
            )
            assertNotNull(preference)
            assertEquals(activity.getString(app.labelRes), preference!!.title)
        }
        val homeColor = screen.findPreference<Preference>("launcher_color_home")
        assertNotNull(homeColor)
        assertEquals(activity.getString(R.string.app_name), homeColor!!.title)
        BuiltInApp.available.forEach { app ->
            assertNotNull(
                screen.findPreference<Preference>(
                    "launcher_color_${app.aliasPrefix!!.substringAfterLast('.').lowercase()}"
                )
            )
        }
        assertTrue(screen.findPreference<Preference>("launcher_icons_info") is LauncherIconsHeaderPreference)
        val soon = screen.findPreference<SoonAppsPreference>("launcher_soon")!!
        assertEquals(activity.getString(R.string.launcher_soon_title), soon.title)
    }

    @Test
    fun blackNightModeToggleWritesTheSharedSetting() {
        launch(SettingsActivity.SECTION_APPEARANCE)
        val preference = preferenceFragment().preferenceScreen
            .findPreference<BlackNightModePreference>(activity.getString(R.string.pref_key_black_night_mode))!!
        val original = preference.isChecked
        // The Settings singleton keeps the preferences of the first test's application; read the screen's own.
        val stored = { preference.sharedPreferences!!.getBoolean(preference.key, !original) }
        try {
            preference.isChecked = !original
            assertEquals(!original, stored())
            preference.isChecked = original
            assertEquals(original, stored())
        } finally {
            preference.isChecked = original
        }
    }

    @Test
    fun musicPageShowsItsPreviewAndUsesTheMusicAccentSetting() {
        launch(SettingsActivity.SECTION_MUSIC)
        val preference = preferenceFragment().preferenceScreen
            .findPreference<MusicLookPreviewPreference>("music_preview")!!

        assertFalse(preference.isSelectable)
        assertFalse(preference.isPersistent)
        assertEquals(Settings.MUSIC_ACCENT, activity.appAccent)
    }

    private fun launch(section: String?) {
        controller = Robolectric.buildActivity(
            SettingsActivity::class.java, SettingsActivity.createIntent(section)
        ).setup()
    }

    private fun preferenceFragment(): SettingsPreferenceFragment =
        activity.supportFragmentManager.fragments.single { it is SettingsFragment }
            .childFragmentManager.fragments.single() as SettingsPreferenceFragment

    private fun PreferenceGroup.keysRecursively(): List<String> =
        (0 until preferenceCount).flatMap { index ->
            val preference = getPreference(index)
            (listOfNotNull(preference.key) +
                if (preference is PreferenceGroup) preference.keysRecursively() else emptyList())
        }
}
