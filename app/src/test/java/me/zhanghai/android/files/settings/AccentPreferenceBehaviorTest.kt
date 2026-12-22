/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import androidx.preference.PreferenceViewHolder
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController

@RunWith(RobolectricTestRunner::class)
class AccentPreferenceBehaviorTest {
    private lateinit var controller: ActivityController<SettingsActivity>

    @Before
    fun setUp() {
        useRobolectricApplication()
        Settings.MOTION.putValue("off")
        Settings.WALLPAPER_COLORS.putValue(false)
        Settings.ACCENT.putValue("aurora")
        controller = launch(SettingsActivity.SECTION_APPEARANCE)
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
    }

    private fun launch(section: String): ActivityController<SettingsActivity> = Robolectric.buildActivity(
        SettingsActivity::class.java, SettingsActivity.createIntent(section)
    ).setup()

    private fun fragment(): SettingsPreferenceFragment {
        val outer = controller.get().supportFragmentManager.fragments.single() as SettingsFragment
        return outer.childFragmentManager.fragments.filterIsInstance<SettingsPreferenceFragment>().single()
    }

    private fun bind(preference: AccentPreference): View {
        val root = LayoutInflater.from(controller.get()).inflate(
            R.layout.accent_preference, FrameLayout(controller.get()), false
        )
        preference.onBindViewHolder(PreferenceViewHolder.createInstanceForTests(root))
        return root
    }

    @Test
    fun showsNamedChoicesAndPersistsTheTappedAccent() {
        val preference = fragment().findPreference<AccentPreference>(
            controller.get().getString(R.string.pref_key_accent)
        )!!
        val root = bind(preference)
        val swatches = root.findViewById<SwatchRowsLayout>(R.id.swatches)
        val expectedNames = controller.get().resources.getStringArray(R.array.settings_accent_entries).toList()

        assertEquals(expectedNames.size, swatches.childCount)
        assertEquals(expectedNames, (0 until swatches.childCount).map {
            swatches.getChildAt(it).contentDescription.toString()
        })
        assertEquals(1, (0 until swatches.childCount).count { swatches.getChildAt(it).isSelected })

        swatches.getChildAt(1).performClick()
        val expectedValue = controller.get().resources.getStringArray(R.array.pref_entry_values_accent)[1]
        assertEquals(expectedValue, preference.sharedPreferences!!.getString(preference.key, null))
        assertEquals(expectedNames[1], preference.summary.toString())
        assertTrue(swatches.getChildAt(1).isSelected)
        assertFalse(swatches.getChildAt(0).isSelected)
    }

    @Test
    fun wallpaperDynamicColorDisablesAndReenablesBothAccentRows() {
        val switch = fragment().findPreference<androidx.preference.SwitchPreferenceCompat>(
            controller.get().getString(R.string.pref_key_wallpaper_colors)
        )!!
        val accent = fragment().findPreference<AccentPreference>(controller.get().getString(R.string.pref_key_accent))!!
        val custom = fragment().findPreference<CustomAccentPreference>(
            controller.get().getString(R.string.pref_key_accent_custom_color)
        )!!

        assertTrue(accent.isEnabled)
        assertTrue(custom.isEnabled)
        switch.isChecked = true
        assertFalse(accent.isEnabled)
        assertFalse(custom.isEnabled)
        switch.isChecked = false
        assertTrue(accent.isEnabled)
        assertTrue(custom.isEnabled)
    }

    @Test
    fun appAccentAddsSameAsOrdoBeforeTheSixColors() {
        controller.pause().stop().destroy()
        Settings.MUSIC_ACCENT.putValue("ordo")
        controller = launch(SettingsActivity.SECTION_MUSIC)
        val preference = fragment().findPreference<AppAccentPreference>(
            controller.get().getString(R.string.pref_key_music_accent)
        )!!
        val root = bind(preference)
        val swatches = root.findViewById<SwatchRowsLayout>(R.id.swatches)

        assertEquals(7, swatches.childCount)
        assertEquals(
            controller.get().getString(R.string.settings_accent_same_as_ordo),
            swatches.getChildAt(0).contentDescription.toString()
        )
        assertTrue(swatches.getChildAt(0).isSelected)
        assertEquals(controller.get().getString(R.string.settings_accent_same_as_ordo), preference.summary.toString())
    }
}
