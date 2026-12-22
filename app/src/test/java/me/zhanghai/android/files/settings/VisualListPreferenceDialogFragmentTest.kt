/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
import androidx.preference.PreferenceManager
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

@RunWith(RobolectricTestRunner::class)
class VisualListPreferenceDialogFragmentTest {
    private lateinit var controller: ActivityController<SettingsActivity>

    @Before
    fun setUp() {
        useRobolectricApplication()
        setMotion("off")
        controller = Robolectric.buildActivity(
            SettingsActivity::class.java,
            SettingsActivity.createIntent(SettingsActivity.SECTION_APPEARANCE)
        ).setup()
    }

    // The Settings singleton keeps the preferences of the first test's application, the screen uses the current one:
    // write to both (Motion reads the singleton, the preference reads the screen's).
    private fun setMotion(value: String) {
        Settings.MOTION.putValue(value)
        PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication()).edit()
            .putString(RuntimeEnvironment.getApplication().getString(R.string.pref_key_motion), value).commit()
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
    }

    private fun settingsFragment(): SettingsPreferenceFragment {
        val outer = controller.get().supportFragmentManager.fragments.single() as SettingsFragment
        return outer.childFragmentManager.fragments.filterIsInstance<SettingsPreferenceFragment>().single()
    }

    private fun dialogFragment(): VisualListPreferenceDialogFragment =
        settingsFragment().parentFragmentManager.fragments
            .filterIsInstance<VisualListPreferenceDialogFragment>().single()

    private fun descendants(view: View): List<View> = buildList {
        add(view)
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) addAll(descendants(view.getChildAt(index)))
        }
    }

    private fun open(preference: VisualListPreference): VisualListPreferenceDialogFragment {
        settingsFragment().onDisplayPreferenceDialog(preference)
        controller.get().supportFragmentManager.executePendingTransactions()
        settingsFragment().parentFragmentManager.executePendingTransactions()
        return dialogFragment()
    }

    @Test
    fun showsEveryChoiceAndMarksThePersistedChoice() {
        val preference = settingsFragment().findPreference<VisualListPreference>(
            controller.get().getString(R.string.pref_key_motion)
        )!!
        val dialog = open(preference).dialog as AlertDialog
        val rows = descendants(dialog.window!!.decorView).filter { it.contentDescription != null }
            .filter { candidate -> preference.entries.any { it.toString() == candidate.contentDescription.toString() } }

        assertEquals(preference.entries.map { it.toString() }, rows.map { it.contentDescription.toString() })
        assertEquals(1, rows.count { it.isSelected })
        assertEquals(
            preference.entries[preference.findIndexOfValue("off")].toString(),
            rows.single { it.isSelected }.contentDescription.toString()
        )
        // A choice is saved by tapping its row: no positive button may be visible.
        assertTrue(dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.visibility != View.VISIBLE)
    }

    @Test
    fun tappingAChoicePersistsItAndUpdatesTheSummary() {
        val preference = settingsFragment().findPreference<VisualListPreference>(
            controller.get().getString(R.string.pref_key_motion)
        )!!
        val fragment = open(preference)
        val dialog = fragment.dialog as AlertDialog
        val subtleIndex = preference.findIndexOfValue("subtle")
        descendants(dialog.window!!.decorView).single {
            it.contentDescription?.toString() == preference.entries[subtleIndex].toString()
        }.performClick()
        // The dialog leaves after the row's picture has played (260 ms with motion on).
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        settingsFragment().parentFragmentManager.executePendingTransactions()

        assertEquals("subtle", preference.value)
        assertEquals(preference.entries[subtleIndex].toString(), preference.summary.toString())
        assertFalse(fragment.isAdded)
    }

    @Test
    fun rejectedChoiceDoesNotChangeTheStoredValue() {
        val preference = settingsFragment().findPreference<VisualListPreference>(
            controller.get().getString(R.string.pref_key_motion)
        )!!
        preference.setOnPreferenceChangeListener { _, _ -> false }
        val dialog = open(preference).dialog as AlertDialog
        val fullIndex = preference.findIndexOfValue("full")
        descendants(dialog.window!!.decorView).single {
            it.contentDescription?.toString() == preference.entries[fullIndex].toString()
        }.performClick()

        assertEquals("off", preference.value)
    }

    @Test
    fun recreationKeepsTheDialogAndItsSelectedChoice() {
        val preference = settingsFragment().findPreference<VisualListPreference>(
            controller.get().getString(R.string.pref_key_motion)
        )!!
        open(preference)

        controller.recreate()

        val restoredPreference = settingsFragment().findPreference<VisualListPreference>(
            controller.get().getString(R.string.pref_key_motion)
        )!!
        val restored = dialogFragment()
        val rows = descendants((restored.dialog as AlertDialog).window!!.decorView).filter { candidate ->
            restoredPreference.entries.any { it.toString() == candidate.contentDescription?.toString() }
        }
        assertEquals(1, rows.count { it.isSelected })
        assertEquals(
            restoredPreference.entries[restoredPreference.findIndexOfValue("off")].toString(),
            rows.single { it.isSelected }.contentDescription.toString()
        )
    }

    @Test
    fun choiceIsSavedBeforeRecreationAndRestoredDialogCloses() {
        setMotion("full")
        val preference = settingsFragment().findPreference<VisualListPreference>(
            controller.get().getString(R.string.pref_key_home_header_position)
        )!!
        val fragment = open(preference)
        val bottomIndex = preference.findIndexOfValue("bottom")
        descendants((fragment.dialog as AlertDialog).window!!.decorView).single {
            it.contentDescription?.toString() == preference.entries[bottomIndex].toString()
        }.performClick()
        val headerKey = controller.get().getString(R.string.pref_key_home_header_position)
        assertEquals("bottom", preference.sharedPreferences!!.getString(headerKey, null))

        controller.recreate()
        settingsFragment().parentFragmentManager.executePendingTransactions()

        assertTrue(
            settingsFragment().parentFragmentManager.fragments
                .filterIsInstance<VisualListPreferenceDialogFragment>().isEmpty()
        )
        assertEquals(
            "bottom",
            settingsFragment().preferenceManager.sharedPreferences!!.getString(headerKey, null)
        )
    }
}
