/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.content.DialogInterface
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
class LicensesDialogFragmentTest {
    @Test
    fun licensesDialogShowsWebContentAndSurvivesActivityRecreation() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles)
        val activity = controller.setup().get()
        LicensesDialogFragment().show(activity.supportFragmentManager, "licenses")
        shadowOf(android.os.Looper.getMainLooper()).idle()
        activity.supportFragmentManager.executePendingTransactions()

        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(activity.getString(R.string.about_licenses_title), titleOf(dialog))
        assertEquals(activity.getString(R.string.close), dialog.getButton(DialogInterface.BUTTON_NEGATIVE).text)
        assertTrue(allViews(dialog.window!!.decorView).any { it is WebView })

        val recreatedActivity = controller.recreate().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val restoredDialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(recreatedActivity.getString(R.string.about_licenses_title), titleOf(restoredDialog))
        assertTrue(allViews(restoredDialog.window!!.decorView).any { it is WebView })
        assertNotNull(
            recreatedActivity.supportFragmentManager.findFragmentByTag("licenses") as LicensesDialogFragment
        )
    }

    @Test
    fun allNoticesInLicensesXmlParse() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val notices = de.psdev.licensesdialog.NoticesXmlParser.parse(context.resources.openRawResource(R.raw.licenses))
        assertTrue(notices.notices.isNotEmpty())
    }

    private fun titleOf(dialog: AlertDialog): CharSequence? =
        dialog.findViewById<android.widget.TextView>(androidx.appcompat.R.id.alertTitle)?.text

    private fun allViews(root: View): List<View> =
        listOf(root) + if (root is ViewGroup) {
            (0 until root.childCount).flatMap { allViews(root.getChildAt(it)) }
        } else {
            emptyList()
        }
}
