/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.graphics.Color
import android.os.Looper
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import com.google.android.material.textfield.TextInputLayout
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.theme.custom.CustomAccent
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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CustomAccentPreferenceTest {
    private lateinit var controller: ActivityController<SettingsActivity>

    @Before
    fun setUp() {
        useRobolectricApplication()
        Settings.MOTION.putValue("off")
        Settings.WALLPAPER_COLORS.putValue(false)
        Settings.ACCENT.putValue("aurora")
        Settings.ACCENT_CUSTOM_COLOR.putValue("not-a-color")
        controller = Robolectric.buildActivity(
            SettingsActivity::class.java,
            SettingsActivity.createIntent(SettingsActivity.SECTION_APPEARANCE)
        ).setup()
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
    }

    private fun settingsFragment(): SettingsPreferenceFragment {
        val outer = controller.get().supportFragmentManager.fragments.single() as SettingsFragment
        return outer.childFragmentManager.fragments.filterIsInstance<SettingsPreferenceFragment>().single()
    }

    private fun preference(): CustomAccentPreference = settingsFragment().findPreference(
        controller.get().getString(R.string.pref_key_accent_custom_color)
    )!!

    private fun openDialog(): CustomAccentDialogFragment {
        settingsFragment().onDisplayPreferenceDialog(preference())
        settingsFragment().parentFragmentManager.executePendingTransactions()
        return settingsFragment().parentFragmentManager.fragments
            .filterIsInstance<CustomAccentDialogFragment>().single()
    }

    @Test
    fun unreadableStoredColorFallsBackAndChoosingPersistsColorAndCustomMode() {
        val preference = preference()
        val default = controller.get().getString(R.string.pref_default_value_accent_custom_color)
        assertEquals(default, preference.hex)
        assertEquals(controller.get().getString(R.string.settings_accent_custom_summary), preference.summary.toString())

        val color = Color.rgb(0x12, 0x34, 0x56)
        preference.choose(color)

        assertEquals("#123456", preference.hex)
        assertEquals("#123456", preference.sharedPreferences!!.getString(preference.key, null))
        assertEquals(CustomAccent.VALUE, preference.sharedPreferences!!.getString(
            controller.get().getString(R.string.pref_key_accent), null
        ))
        assertEquals(color, customAccentSeed(preference, controller.get().getString(R.string.pref_key_accent)))
        assertEquals("#123456", preference.summary.toString())
    }

    @Test
    fun dialogDistinguishesIncompleteInvalidAndValidHex() {
        val fragment = openDialog()
        val dialog = fragment.dialog as AlertDialog
        val edit = dialog.findViewById<EditText>(R.id.hexEdit)!!
        val layout = dialog.findViewById<TextInputLayout>(R.id.hexLayout)!!
        val apply = dialog.getButton(AlertDialog.BUTTON_POSITIVE)

        edit.setText("#1234")
        assertNull(layout.error)
        assertFalse(apply.isEnabled)

        edit.setText("1234567")
        assertNotNull(layout.error)
        assertFalse(apply.isEnabled)

        edit.setText("abcdef")
        assertNull(layout.error)
        assertTrue(apply.isEnabled)
        apply.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        settingsFragment().parentFragmentManager.executePendingTransactions()

        // Read from the preferences the screen uses: the Settings singleton keeps those of the first test's application.
        val prefs = preference().sharedPreferences!!
        assertEquals("#ABCDEF", prefs.getString(preference().key, null))
        assertEquals(CustomAccent.VALUE, prefs.getString(controller.get().getString(R.string.pref_key_accent), null))
    }

    @Test
    fun resultingAccentAdjustsAnExtremeSeedToRemainReadable() {
        val surface = com.google.android.material.color.MaterialColors.getColor(
            controller.get(), com.google.android.material.R.attr.colorSurface, Color.WHITE
        )
        val accent = resultingAccent(controller.get(), Color.WHITE)

        assertTrue(ColorUtils.calculateContrast(accent, surface) >= 3.0)
    }

    @Test
    fun dialogTextSurvivesActivityRecreationWithoutBeingApplied() {
        val dialog = openDialog().dialog as AlertDialog
        dialog.findViewById<EditText>(R.id.hexEdit)!!.setText("#654321")

        controller.recreate()

        val restored = settingsFragment().parentFragmentManager.fragments
            .filterIsInstance<CustomAccentDialogFragment>().single()
        val restoredDialog = restored.dialog as AlertDialog
        assertEquals("#654321", restoredDialog.findViewById<EditText>(R.id.hexEdit)!!.text.toString())
        assertEquals("aurora", Settings.ACCENT.value)
    }
}
