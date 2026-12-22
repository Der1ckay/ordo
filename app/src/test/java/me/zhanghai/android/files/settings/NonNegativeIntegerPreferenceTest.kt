/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.os.Parcel
import android.os.Parcelable
import android.text.InputType
import android.text.method.DigitsKeyListener
import android.view.AbsSavedState
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.robolectric.RuntimeEnvironment
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class NonNegativeIntegerPreferenceTest {
    private var controller: ActivityController<PreferenceScreenHostActivity>? = null

    private val activity: PreferenceScreenHostActivity
        get() = controller!!.get()

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
    }

    private fun launch(): NonNegativeIntegerPreference {
        controller?.pause()?.stop()?.destroy()
        useRobolectricApplication()
        RuntimeEnvironment.getApplication().defaultPrefs().edit().remove(PORT_KEY).commit()
        controller = launchPreferenceScreen(R.xml.ftp_server)
        return hostOf(controller!!).findPreference(PORT_KEY)!!
    }

    @Test
    fun defaultIsPersistedAndInvalidTextIsRejected() {
        val preference = launch()
        assertEquals(2121, preference.integer)
        assertEquals("2121", preference.text)
        assertEquals("2121", preference.summary.toString())
        assertEquals(2121, activity.defaultPrefs().getInt(PORT_KEY, -1))

        preference.setText("8080")
        idleMain()
        assertEquals(8080, preference.integer)
        assertEquals("8080", preference.summary.toString())
        assertEquals(8080, activity.defaultPrefs().getInt(PORT_KEY, -1))

        listOf("-1", "nope", "", "2147483648", " 5", "-", null).forEach { rejected ->
            preference.setText(rejected)
            assertEquals(8080, preference.integer)
            assertEquals(8080, activity.defaultPrefs().getInt(PORT_KEY, -1))
        }

        preference.setText("+5")
        assertEquals(5, preference.integer)
        preference.setText("00042")
        assertEquals(42, preference.integer)
        preference.setText("2147483647")
        assertEquals(Int.MAX_VALUE, preference.integer)
        preference.setText("0")
        assertEquals(0, preference.integer)
        assertEquals("0", preference.text)
        assertTrue(preference.isEnabled)
        assertFalse(preference.shouldDisableDependents())
    }

    @Test
    fun negativeAssignmentIsIgnoredUntilARealValueIsSet() {
        launch()
        val preference = NonNegativeIntegerPreference(activity)
        preference.key = "ephemeral_negative"
        preference.isPersistent = false
        preference.integer = -5
        assertEquals(0, preference.integer)
        preference.integer = 4
        preference.integer = 4
        preference.integer = -1
        assertEquals(4, preference.integer)
    }

    @Test
    fun dialogRejectsNegativeAndEmptyAndAcceptsAPort() {
        val preference = launch()
        val dialog = clickForDialog(preference)
        val edit = dialog.editText()
        assertTrue(edit.keyListener is DigitsKeyListener)
        assertEquals(InputType.TYPE_CLASS_NUMBER, edit.inputType and InputType.TYPE_MASK_CLASS)
        assertEquals(0, edit.inputType and InputType.TYPE_NUMBER_FLAG_SIGNED)
        assertEquals(0, edit.inputType and InputType.TYPE_NUMBER_FLAG_DECIMAL)

        edit.setText("-5")
        dialog.clickButton(AlertDialog.BUTTON_POSITIVE)
        assertEquals(2121, preference.integer)

        val empty = clickForDialog(preference)
        empty.editText().setText("")
        empty.clickButton(AlertDialog.BUTTON_POSITIVE)
        assertEquals(2121, preference.integer)

        val accepted = clickForDialog(preference)
        accepted.editText().setText("42")
        accepted.clickButton(AlertDialog.BUTTON_POSITIVE)
        assertEquals(42, preference.integer)
        assertEquals(42, activity.defaultPrefs().getInt(PORT_KEY, -1))
        assertEquals("42", preference.summary.toString())
    }

    @Test
    fun dependentsFollowEnabledRatherThanTheText() {
        val preference = launch()
        preference.setText("0")
        val child = Preference(activity)
        child.key = "depends_on_port"
        hostOf(controller!!).preferenceScreen.addPreference(child)
        child.dependency = preference.key

        assertFalse(preference.shouldDisableDependents())
        assertTrue(child.isEnabled)
        preference.isEnabled = false
        idleMain()
        assertTrue(preference.shouldDisableDependents())
        assertFalse(child.isEnabled)
        preference.isEnabled = true
        idleMain()
        assertTrue(child.isEnabled)
    }

    @Test
    fun nonPersistentStateRoundTripsAndPersistentStateDoesNot() {
        launch()
        val persistentProbe = NonNegativeIntegerPreference(activity)
        persistentProbe.key = "persistent_port"
        persistentProbe.integer = 9
        val persistent = persistentProbe.save()
        assertFalse(persistent!!.javaClass.name.contains("NonNegativeIntegerPreference"))

        val preference = NonNegativeIntegerPreference(activity)
        preference.key = "ephemeral_port"
        preference.isPersistent = false
        preference.integer = 77
        val saved = parcelCopy(preference.save()!!, preference.javaClass.classLoader)
        assertTrue(saved.javaClass.name.contains("NonNegativeIntegerPreference"))

        val restored = NonNegativeIntegerPreference(activity)
        restored.key = "ephemeral_port_2"
        restored.isPersistent = false
        restored.restore(saved)
        assertEquals(77, restored.integer)

        restored.restore(null)
        restored.restore(AbsSavedState.EMPTY_STATE)
        assertEquals(77, restored.integer)
    }

    @Test
    fun rotationAndProcessDeathKeepThePort() {
        val preference = launch()
        preference.setText("9090")
        idleMain()

        controller!!.rotate()
        val rotated = hostOf(controller!!).findPreference<NonNegativeIntegerPreference>(PORT_KEY)!!
        assertEquals(9090, rotated.integer)
        assertEquals("9090", rotated.summary.toString())

        controller = relaunchFromSavedState(controller!!)
        val restored = hostOf(controller!!).findPreference<NonNegativeIntegerPreference>(PORT_KEY)!!
        assertEquals(9090, restored.integer)
        assertEquals(9090, activity.defaultPrefs().getInt(PORT_KEY, -1))
    }

    @Test
    fun allConstructorsInstallADigitListener() {
        launch()
        listOf(
            NonNegativeIntegerPreference(activity),
            NonNegativeIntegerPreference(activity, null),
            NonNegativeIntegerPreference(activity, null, 0),
            NonNegativeIntegerPreference(activity, null, 0, 0)
        ).forEach { preference ->
            assertNotNull(preference.onBindEditTextListener)
            preference.key = "ctor_${preference.hashCode()}"
            preference.isPersistent = false
            preference.setText("3")
            assertEquals(3, preference.integer)
        }
    }

    private fun Preference.save(): Parcelable? =
        Preference::class.java.getDeclaredMethod("onSaveInstanceState")
            .apply { isAccessible = true }.invoke(this) as Parcelable?

    private fun Preference.restore(state: Parcelable?) {
        Preference::class.java.getDeclaredMethod("onRestoreInstanceState", Parcelable::class.java)
            .apply { isAccessible = true }.invoke(this, state)
    }

    private fun parcelCopy(saved: Parcelable, loader: ClassLoader?): Parcelable {
        val parcel = Parcel.obtain()
        parcel.writeParcelable(saved, 0)
        parcel.setDataPosition(0)
        val copy = parcel.readParcelable<Parcelable>(loader)
        parcel.recycle()
        return copy!!
    }

    companion object {
        private const val PORT_KEY = "key_ftp_server_port"
    }
}
