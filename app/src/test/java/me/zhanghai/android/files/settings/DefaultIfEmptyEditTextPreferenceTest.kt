/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import androidx.appcompat.app.AlertDialog
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.robolectric.RuntimeEnvironment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class DefaultIfEmptyEditTextPreferenceTest {
    private var controller: ActivityController<PreferenceScreenHostActivity>? = null

    private val activity: PreferenceScreenHostActivity
        get() = controller!!.get()

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
    }

    private fun launch(): DefaultIfEmptyEditTextPreference {
        controller?.pause()?.stop()?.destroy()
        useRobolectricApplication()
        RuntimeEnvironment.getApplication().defaultPrefs().edit().remove(USERNAME_KEY).commit()
        controller = launchPreferenceScreen(R.xml.ftp_server)
        return hostOf(controller!!).findPreference(USERNAME_KEY)!!
    }

    @Test
    fun emptyAndNullTextRestoreTheXmlDefault() {
        val preference = launch()
        assertEquals("admin", preference.text)
        assertEquals("admin", preference.summary.toString())
        assertEquals("admin", activity.defaultPrefs().getString(USERNAME_KEY, null))

        preference.setText("")
        assertEquals("admin", preference.text)
        preference.setText(null)
        assertEquals("admin", preference.text)
        assertEquals("admin", activity.defaultPrefs().getString(USERNAME_KEY, null))

        preference.setText("alice")
        idleMain()
        assertEquals("alice", preference.text)
        assertEquals("alice", preference.summary.toString())
        assertEquals("alice", activity.defaultPrefs().getString(USERNAME_KEY, null))
    }

    @Test
    fun whitespaceAndAVeryLongNameAreStoredAsTyped() {
        val preference = launch()
        preference.setText(" ")
        assertEquals(" ", preference.text)
        assertEquals(" ", preference.summary.toString())

        val longName = "u".repeat(400)
        preference.setText(longName)
        idleMain()
        assertEquals(longName, preference.text)
        assertEquals(longName, activity.defaultPrefs().getString(USERNAME_KEY, null))
        assertEquals(longName, preference.summary.toString())
    }

    @Test
    fun dialogEmptyRestoresAdminAndCancelKeepsThePreviousName() {
        val preference = launch()
        preference.setText("alice")
        idleMain()

        val cancelled = clickForDialog(preference)
        cancelled.editText().setText("discarded")
        cancelled.clickButton(AlertDialog.BUTTON_NEGATIVE)
        assertEquals("alice", preference.text)

        val cleared = clickForDialog(preference)
        cleared.editText().setText("")
        cleared.clickButton(AlertDialog.BUTTON_POSITIVE)
        assertEquals("admin", preference.text)
        assertEquals("admin", preference.summary.toString())

        val typed = clickForDialog(preference)
        typed.editText().setText("bob")
        typed.clickButton(AlertDialog.BUTTON_POSITIVE)
        assertEquals("bob", preference.text)
        assertEquals("bob", activity.defaultPrefs().getString(USERNAME_KEY, null))
    }

    @Test
    fun setDefaultValueReplacesTheFallbackIncludingNull() {
        val preference = launch()
        preference.setDefaultValue("fallback")
        preference.setText("")
        assertEquals("fallback", preference.text)
        preference.setText(null)
        assertEquals("fallback", preference.text)

        val bare = DefaultIfEmptyEditTextPreference(activity)
        bare.key = "empty_default_bare"
        hostOf(controller!!).preferenceScreen.addPreference(bare)
        bare.setDefaultValue(null)
        bare.setText("")
        assertNull(bare.text)
        bare.setText(null)
        assertNull(bare.text)
        bare.setText("kept")
        assertEquals("kept", bare.text)
    }

    @Test
    fun rotationAndProcessDeathKeepTheUsername() {
        val preference = launch()
        preference.setText("carol")
        idleMain()

        controller!!.rotate()
        assertEquals(
            "carol",
            hostOf(controller!!).findPreference<DefaultIfEmptyEditTextPreference>(USERNAME_KEY)!!.text
        )

        controller = relaunchFromSavedState(controller!!)
        val restored = hostOf(controller!!).findPreference<DefaultIfEmptyEditTextPreference>(USERNAME_KEY)!!
        assertEquals("carol", restored.text)
        assertEquals("carol", restored.summary.toString())
    }

    @Test
    fun allConstructorsAcceptAReplacementDefault() {
        launch()
        listOf(
            DefaultIfEmptyEditTextPreference(activity),
            DefaultIfEmptyEditTextPreference(activity, null),
            DefaultIfEmptyEditTextPreference(activity, null, 0),
            DefaultIfEmptyEditTextPreference(activity, null, 0, 0)
        ).forEachIndexed { index, preference ->
            preference.key = "ctor_username_$index"
            hostOf(controller!!).preferenceScreen.addPreference(preference)
            preference.setDefaultValue("fallback$index")
            preference.setText("")
            assertEquals("fallback$index", preference.text)
        }
    }

    companion object {
        private const val USERNAME_KEY = "key_ftp_server_username"
    }
}
