/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.content.DialogInterface
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.preference.DialogPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
class MaterialPreferenceDialogFragmentCompatTest {
    @Test
    fun preferenceDialogReportsPositiveAndNegativeDismissals() {
        val activity = newActivity()
        val positiveFragment = TestPreferenceDialogFragment().apply {
            suppliedPreference = object : DialogPreference(activity) {}.apply {
                dialogTitle = "Confirm"
                dialogMessage = "Do the action?"
                positiveButtonText = "Accept"
                negativeButtonText = "Cancel"
            }
        }
        positiveFragment.show(activity.supportFragmentManager, "positive")
        settle(activity)
        val positiveDialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals("Confirm", positiveDialog.findViewById<android.widget.TextView>(androidx.appcompat.R.id.alertTitle)!!.text)
        assertEquals("Do the action?", positiveDialog.findViewById<android.widget.TextView>(android.R.id.message)!!.text)
        positiveDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        settle(activity)
        assertEquals(true, positiveFragment.closedWithPositiveResult)

        val negativeFragment = TestPreferenceDialogFragment().apply {
            suppliedPreference = object : DialogPreference(activity) {}.apply {
                dialogTitle = "Confirm"
                negativeButtonText = "Cancel"
            }
        }
        negativeFragment.show(activity.supportFragmentManager, "negative")
        settle(activity)
        val negativeDialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertNotNull(negativeDialog.getButton(DialogInterface.BUTTON_NEGATIVE))
        negativeDialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        settle(activity)
        assertEquals(false, negativeFragment.closedWithPositiveResult)
    }

    @Test
    fun listPreferenceCommitsOnlyAnAcceptedPositiveSelection() {
        val activity = newActivity()
        val preference = listPreference(activity)
        val fragment = listFragment(activity, preference)
        fragment.show(activity.supportFragmentManager, "list")
        settle(activity)
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(0, dialog.listView.checkedItemPosition)

        val list = dialog.listView
        list.performItemClick(list.getChildAt(1), 1, list.adapter.getItemId(1))
        settle(activity)

        assertEquals("second", preference.value)

        val vetoedPreference = listPreference(activity).apply {
            setOnPreferenceChangeListener { _, _ -> false }
        }
        val vetoedFragment = listFragment(activity, vetoedPreference)
        vetoedFragment.show(activity.supportFragmentManager, "vetoed")
        settle(activity)
        val vetoedDialog = ShadowDialog.getLatestDialog() as AlertDialog
        val vetoedList = vetoedDialog.listView
        vetoedList.performItemClick(vetoedList.getChildAt(1), 1, vetoedList.adapter.getItemId(1))
        settle(activity)
        assertEquals("first", vetoedPreference.value)
    }

    @Test
    fun cancellingListPreferenceKeepsTheOriginalValue() {
        val activity = newActivity()
        val preference = listPreference(activity)
        listFragment(activity, preference)
            .show(activity.supportFragmentManager, "cancel")
        settle(activity)
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog

        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()

        settle(activity)

        assertEquals("first", preference.value)
    }

    private fun settle(activity: AppCompatActivity) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        activity.supportFragmentManager.executePendingTransactions()
    }

    private fun newActivity(): AppCompatActivity {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles)
        return controller.setup().get()
    }

    private fun listPreference(activity: AppCompatActivity) = ListPreference(activity).apply {
        key = "choice"
        entries = arrayOf("First", "Second")
        entryValues = arrayOf("first", "second")
        value = "first"
        dialogTitle = "Choose"
        negativeButtonText = "Cancel"
    }

    class TestPreferenceDialogFragment : MaterialPreferenceDialogFragmentCompat() {
        lateinit var suppliedPreference: DialogPreference
        var closedWithPositiveResult: Boolean? = null
            private set

        override val preference: DialogPreference
            get() = suppliedPreference

        override fun onDialogClosed(positiveResult: Boolean) {
            closedWithPositiveResult = positiveResult
        }
    }

    // MaterialListPreferenceDialogFragmentCompat is final, so it is wired the way the real screen does it.
    class PreferenceHost : Fragment(), DialogPreference.TargetFragment {
        var preference: ListPreference? = null

        @Suppress("UNCHECKED_CAST")
        override fun <T : Preference> findPreference(key: CharSequence): T? =
            preference?.takeIf { it.key == key.toString() } as T?
    }

    @Suppress("DEPRECATION")
    private fun listFragment(
        activity: AppCompatActivity,
        preference: ListPreference
    ): MaterialListPreferenceDialogFragmentCompat {
        val host = PreferenceHost().also { it.preference = preference }
        activity.supportFragmentManager.beginTransaction().add(host, "host-${preference.hashCode()}")
            .commitNow()
        return MaterialListPreferenceDialogFragmentCompat().apply {
            arguments = Bundle().apply { putString(MaterialPreferenceDialogFragmentCompat.ARG_KEY, preference.key) }
            setTargetFragment(host, 0)
        }
    }
}
