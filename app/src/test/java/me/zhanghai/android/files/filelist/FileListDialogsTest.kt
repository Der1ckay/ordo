/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.filelist

import android.content.DialogInterface
import android.os.Looper
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.DialogFragment
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

/** The question dialogs of the file list: their text, their buttons and what the parent hears for each. */
@RunWith(RobolectricTestRunner::class)
class FileListDialogsTest {
    private lateinit var controller: ActivityController<AppCompatActivity>

    private class Case(
        val name: String,
        val show: (DialogHostFragment) -> Unit,
        val message: Int,
        val positiveText: Int,
        val prefix: String
    )

    private val cases = listOf(
        Case(
            "storage", { ShowRequestStoragePermissionRationaleDialogFragment.show(it) },
            R.string.storage_permission_rationale_message, android.R.string.ok, "storage"
        ),
        Case(
            "storage in settings", { ShowRequestStoragePermissionInSettingsRationaleDialogFragment.show(it) },
            R.string.storage_permission_permanently_denied_message, R.string.open_settings, "storageSettings"
        ),
        Case(
            "notification", { ShowRequestNotificationPermissionRationaleDialogFragment.show(it) },
            R.string.notification_permission_rationale_message, android.R.string.ok, "notification"
        ),
        Case(
            "notification in settings",
            { ShowRequestNotificationPermissionInSettingsRationaleDialogFragment.show(it) },
            R.string.notification_permission_permanently_denied_message, R.string.open_settings,
            "notificationSettings"
        ),
        Case(
            "all files", { ShowRequestAllFilesAccessRationaleDialogFragment.show(it) },
            R.string.all_files_access_rationale_message, android.R.string.ok, "allFiles"
        )
    )

    @Before
    fun setUp() {
        useRobolectricApplication()
        DialogHostFragment.calls.clear()
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles_Material3)
        controller.setup()
        controller.get().supportFragmentManager.beginTransaction()
            .add(DialogHostFragment(), "host").commitNow()
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        DialogHostFragment.calls.clear()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private val host: DialogHostFragment
        get() = controller.get().supportFragmentManager.findFragmentByTag("host") as DialogHostFragment

    private fun dialog(): AlertDialog {
        idle()
        val fragment = host.childFragmentManager.fragments.single() as DialogFragment
        return fragment.dialog as AlertDialog
    }

    private fun recreate() {
        controller.recreate()
        idle()
    }

    private fun AlertDialog.click(which: Int) {
        getButton(which).performClick()
        idle()
    }

    private fun AlertDialog.message() = findViewById<TextView>(android.R.id.message)!!.text.toString()

    @Test
    fun everyRationaleShowsItsTextAndTwoButtons() {
        for (case in cases) {
            case.show(host)
            val dialog = dialog()
            val context = controller.get()
            assertEquals(case.name, context.getString(case.message), dialog.message())
            assertEquals(case.name, context.getString(case.positiveText), dialog.getButton(DialogInterface.BUTTON_POSITIVE).text)
            assertEquals(
                case.name, context.getString(android.R.string.cancel),
                dialog.getButton(DialogInterface.BUTTON_NEGATIVE).text
            )
            assertEquals(case.name, android.view.View.GONE, dialog.getButton(DialogInterface.BUTTON_NEUTRAL).visibility)
            dialog.click(DialogInterface.BUTTON_NEGATIVE)
            assertTrue(case.name, host.childFragmentManager.fragments.isEmpty())
        }
    }

    @Test
    fun positiveAnswersYesAndNegativeAnswersNoExactlyOnce() {
        for (case in cases) {
            DialogHostFragment.calls.clear()
            case.show(host)
            dialog().click(DialogInterface.BUTTON_POSITIVE)
            assertEquals(case.name, listOf("${case.prefix}:true"), DialogHostFragment.calls)
            DialogHostFragment.calls.clear()
            case.show(host)
            dialog().click(DialogInterface.BUTTON_NEGATIVE)
            assertEquals(case.name, listOf("${case.prefix}:false"), DialogHostFragment.calls)
        }
    }

    @Test
    fun backOrTapOutsideCountsAsNo() {
        for (case in cases) {
            DialogHostFragment.calls.clear()
            case.show(host)
            dialog().cancel()
            idle()
            assertEquals(case.name, listOf("${case.prefix}:false"), DialogHostFragment.calls)
            assertTrue(case.name, host.childFragmentManager.fragments.isEmpty())
        }
    }

    @Test
    fun aRationaleSurvivesRotationAndStillAnswers() {
        for (case in cases) {
            DialogHostFragment.calls.clear()
            case.show(host)
            dialog()
            recreate()
            val dialog = dialog()
            assertEquals(case.name, controller.get().getString(case.message), dialog.message())
            assertTrue(case.name, dialog.isShowing)
            dialog.click(DialogInterface.BUTTON_POSITIVE)
            assertEquals(case.name, listOf("${case.prefix}:true"), DialogHostFragment.calls)
        }
    }

    @Test
    fun aCancelledRationaleAfterRotationAnswersNo() {
        ShowRequestStoragePermissionRationaleDialogFragment.show(host)
        dialog()
        recreate()
        dialog().cancel()
        idle()
        assertEquals(listOf("storage:false"), DialogHostFragment.calls)
    }

    @Test
    fun replaceDialogNamesTheFileAndReplacesOnOk() {
        val file = fakeFileItem("/sdcard/Download/report.txt")
        ConfirmReplaceFileDialogFragment.show(file, host)
        val dialog = dialog()
        assertEquals("Replace “report.txt”?", dialog.message())
        assertEquals(
            controller.get().getString(android.R.string.cancel),
            dialog.getButton(DialogInterface.BUTTON_NEGATIVE).text
        )
        dialog.click(DialogInterface.BUTTON_POSITIVE)
        assertEquals(listOf("replace:/sdcard/Download/report.txt"), DialogHostFragment.calls)
    }

    @Test
    fun replaceDialogCancelReplacesNothing() {
        ConfirmReplaceFileDialogFragment.show(fakeFileItem("/sdcard/a.txt"), host)
        dialog().click(DialogInterface.BUTTON_NEGATIVE)
        assertTrue(DialogHostFragment.calls.isEmpty())
        assertTrue(host.childFragmentManager.fragments.isEmpty())
    }

    @Test
    fun replaceDialogCancelledByBackReplacesNothing() {
        ConfirmReplaceFileDialogFragment.show(fakeFileItem("/sdcard/a.txt"), host)
        dialog().cancel()
        idle()
        assertTrue(DialogHostFragment.calls.isEmpty())
    }

    @Test
    fun replaceDialogHandlesVeryLongAndOddNames() {
        val name = "ä".repeat(240) + ".txt"
        ConfirmReplaceFileDialogFragment.show(fakeFileItem("/sdcard/$name"), host)
        assertEquals("Replace “$name”?", dialog().message())
        dialog().click(DialogInterface.BUTTON_POSITIVE)
        assertEquals(listOf("replace:/sdcard/$name"), DialogHostFragment.calls)
    }

    @Test
    fun replaceDialogKeepsItsFileAfterRotation() {
        ConfirmReplaceFileDialogFragment.show(fakeFileItem("/sdcard/keep.txt"), host)
        dialog()
        recreate()
        val dialog = dialog()
        assertEquals("Replace “keep.txt”?", dialog.message())
        dialog.click(DialogInterface.BUTTON_POSITIVE)
        assertEquals(listOf("replace:/sdcard/keep.txt"), DialogHostFragment.calls)
    }

    @Test
    fun apkDialogOffersInstallViewAndCancel() {
        OpenApkDialogFragment.show(fakeFileItem("/sdcard/app.apk"), host)
        val dialog = dialog()
        val context = controller.get()
        assertEquals(context.getString(R.string.file_open_apk_message), dialog.message())
        assertEquals(context.getString(R.string.install), dialog.getButton(DialogInterface.BUTTON_POSITIVE).text)
        assertEquals(context.getString(R.string.view), dialog.getButton(DialogInterface.BUTTON_NEGATIVE).text)
        assertEquals(
            context.getString(android.R.string.cancel), dialog.getButton(DialogInterface.BUTTON_NEUTRAL).text
        )
    }

    @Test
    fun apkInstallInstallsAndDoesNotView() {
        OpenApkDialogFragment.show(fakeFileItem("/sdcard/app.apk"), host)
        dialog().click(DialogInterface.BUTTON_POSITIVE)
        assertEquals(listOf("install:/sdcard/app.apk"), DialogHostFragment.calls)
    }

    @Test
    fun apkViewViewsAndDoesNotInstall() {
        OpenApkDialogFragment.show(fakeFileItem("/sdcard/app.apk"), host)
        dialog().click(DialogInterface.BUTTON_NEGATIVE)
        assertEquals(listOf("view:/sdcard/app.apk"), DialogHostFragment.calls)
    }

    @Test
    fun apkCancelAndBackDoNothing() {
        OpenApkDialogFragment.show(fakeFileItem("/sdcard/app.apk"), host)
        dialog().click(DialogInterface.BUTTON_NEUTRAL)
        assertTrue(DialogHostFragment.calls.isEmpty())
        OpenApkDialogFragment.show(fakeFileItem("/sdcard/app.apk"), host)
        dialog().cancel()
        idle()
        assertTrue(DialogHostFragment.calls.isEmpty())
    }

    @Test
    fun apkChoiceStillWorksAfterRotation() {
        for ((button, expected) in listOf(
            DialogInterface.BUTTON_POSITIVE to "install", DialogInterface.BUTTON_NEGATIVE to "view"
        )) {
            DialogHostFragment.calls.clear()
            OpenApkDialogFragment.show(fakeFileItem("/sdcard/Download/x y.apk"), host)
            dialog()
            recreate()
            val dialog = dialog()
            assertNotNull(dialog)
            assertTrue(dialog.isShowing)
            dialog.click(button)
            assertEquals(listOf("$expected:/sdcard/Download/x y.apk"), DialogHostFragment.calls)
            assertFalse(host.childFragmentManager.fragments.any { (it as DialogFragment).dialog?.isShowing == true })
        }
    }
}
