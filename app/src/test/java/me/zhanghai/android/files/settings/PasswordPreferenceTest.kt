/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.text.InputType
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.robolectric.RuntimeEnvironment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class PasswordPreferenceTest {
    private var controller: ActivityController<PreferenceScreenHostActivity>? = null

    private val activity: PreferenceScreenHostActivity
        get() = controller!!.get()

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
    }

    private fun launch(): PasswordPreference {
        controller?.pause()?.stop()?.destroy()
        useRobolectricApplication()
        RuntimeEnvironment.getApplication().defaultPrefs().edit().remove(PASSWORD_KEY).commit()
        controller = launchPreferenceScreen(R.xml.ftp_server)
        return hostOf(controller!!).findPreference(PASSWORD_KEY)!!
    }

    @Test
    fun summaryIsMaskedWhileThePasswordIsStored() {
        val preference = launch()
        assertSame(PasswordPreference.SimpleSummaryProvider, preference.summaryProvider)
        assertEquals(notSet(), preference.summary.toString())

        preference.setText("secret")
        idleMain()
        assertEquals(bullets("secret"), preference.summary.toString())
        assertEquals("secret", preference.text)
        assertEquals("secret", activity.defaultPrefs().getString(PASSWORD_KEY, null))
    }

    @Test
    fun emptyNullLongAndUnicodePasswords() {
        val preference = launch()
        preference.setText("secret")
        preference.setText("")
        assertEquals(notSet(), preference.summary.toString())
        preference.setText(null)
        assertEquals(notSet(), preference.summary.toString())
        assertEquals("", preference.text.orEmpty())

        val longPassword = "p".repeat(300)
        preference.setText(longPassword)
        assertEquals(bullets(longPassword), preference.summary.toString())
        assertEquals(longPassword, activity.defaultPrefs().getString(PASSWORD_KEY, null))

        val unicode = "pässwörd🔐"
        preference.setText(unicode)
        idleMain()
        assertEquals(bullets(unicode), preference.summary.toString())
        assertEquals(unicode, preference.text)
        assertEquals(unicode, activity.defaultPrefs().getString(PASSWORD_KEY, null))
    }

    @Test
    fun dialogShowsThePasswordWhileTheSummaryStaysMasked() {
        val preference = launch()
        preference.setText("secret")
        idleMain()
        val dialog = clickForDialog(preference)
        val edit = dialog.findViewById<EditText>(android.R.id.edit)!!

        assertEquals("secret", edit.text.toString())
        assertEquals(
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            edit.inputType and InputType.TYPE_MASK_VARIATION
        )
        assertEquals(bullets("secret"), preference.summary.toString())

        edit.setText("next-secret")
        dialog.clickButton(AlertDialog.BUTTON_NEGATIVE)
        assertEquals("secret", preference.text)

        val confirmed = clickForDialog(preference)
        confirmed.editText().setText("")
        confirmed.clickButton(AlertDialog.BUTTON_POSITIVE)
        assertEquals(notSet(), preference.summary.toString())
    }

    @Test
    fun providerMasksTextEvenWhenThePreferenceWasNotInflated() {
        launch()
        val preference = PasswordPreference(activity)
        preference.key = "password_direct"
        hostOf(controller!!).preferenceScreen.addPreference(preference)
        assertNull(preference.summaryProvider)

        preference.setText("secret")
        assertEquals(
            bullets("secret"),
            PasswordPreference.SimpleSummaryProvider.provideSummary(preference).toString()
        )
        preference.setText("")
        assertEquals(
            notSet(),
            PasswordPreference.SimpleSummaryProvider.provideSummary(preference).toString()
        )
    }

    @Test
    fun rotationAndProcessDeathKeepThePasswordMasked() {
        val preference = launch()
        preference.setText("secret")
        idleMain()

        controller!!.rotate()
        val rotated = hostOf(controller!!).findPreference<PasswordPreference>(PASSWORD_KEY)!!
        assertEquals("secret", rotated.text)
        assertEquals(bullets("secret"), rotated.summary.toString())

        controller = relaunchFromSavedState(controller!!)
        val restored = hostOf(controller!!).findPreference<PasswordPreference>(PASSWORD_KEY)!!
        assertEquals("secret", restored.text)
        assertEquals("secret", activity.defaultPrefs().getString(PASSWORD_KEY, null))
    }

    @Test
    fun allConstructorsLeaveTheProviderUnsetUntilXmlAsksForIt() {
        launch()
        listOf(
            PasswordPreference(activity),
            PasswordPreference(activity, null),
            PasswordPreference(activity, null, 0),
            PasswordPreference(activity, null, 0, 0)
        ).forEach { preference ->
            assertNull(preference.summaryProvider)
        }
    }

    private fun notSet(): String = activity.getString(androidx.preference.R.string.not_set)

    private fun bullets(text: String): String = "\u2022".repeat(text.length)

    companion object {
        private const val PASSWORD_KEY = "key_ftp_server_password"
    }
}
