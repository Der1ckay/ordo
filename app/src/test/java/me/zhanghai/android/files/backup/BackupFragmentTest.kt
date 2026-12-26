/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.backup

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.RadioButton
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.google.android.material.textfield.TextInputLayout
import java.io.File
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.filejob.FileJobService
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.idleMainUntil
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.valueCompat
import me.zhanghai.android.files.vault.Vault
import me.zhanghai.android.files.vault.VaultActivity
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
import org.robolectric.shadows.ShadowDialog

/** The backup screen as the user drives it: what it lists, what it refuses to start, and what each status shows. */
@RunWith(RobolectricTestRunner::class)
class BackupFragmentTest {
    private lateinit var controller: ActivityController<BackupActivity>
    private lateinit var storage: File

    private val activity: BackupActivity
        get() = controller.get()

    private val root: View
        get() = activity.supportFragmentManager.fragments.single { it is BackupFragment }.requireView()

    @Before
    fun setUp() {
        useRobolectricApplication()
        application.getSharedPreferences("vault_pin", 0).edit().clear().commit()
        BackupStatusLiveData.value = BackupStatus.Idle
        Settings.BACKUP_EXCLUDED.putValue(emptySet())
        Settings.BACKUP_EXTRA_FOLDERS.putValue(emptySet())
        @Suppress("DEPRECATION")
        storage = Environment.getExternalStorageDirectory()
        for (name in listOf("DCIM/a.jpg", "Music/b.mp3", ".hidden/c", "Android/data/x/d")) {
            File(storage, name).apply { parentFile!!.mkdirs() }.writeText(name)
        }
        File(storage, "Empty").mkdirs()
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) {
            controller.pause().stop().destroy()
        }
        BackupStatusLiveData.value = BackupStatus.Idle
        storage.listFiles()?.forEach { it.deleteRecursively() }
        File(application.noBackupFilesDir, "vault").delete()
    }

    private fun launch() {
        controller = Robolectric.buildActivity(BackupActivity::class.java).setup()
        idleMainUntil { itemTitles().isNotEmpty() }
    }

    private fun <T : View> view(id: Int): T = root.findViewById(id)

    private fun text(id: Int): String = view<TextView>(id).text.toString()

    private val itemList: ViewGroup
        get() = view(R.id.itemList)

    private fun itemRows(): List<View> = (0 until itemList.childCount).map { itemList.getChildAt(it) }

    private fun itemTitles(): List<String> =
        itemRows().map { it.findViewById<TextView>(R.id.titleText).text.toString() }

    private fun row(title: String): View = itemRows().single {
        it.findViewById<TextView>(R.id.titleText).text.toString() == title
    }

    private fun string(id: Int, vararg args: Any): String = activity.getString(id, *args)

    private fun nextStartedActivity(): Intent? = shadowOf(activity).nextStartedActivityForResult?.intent

    private fun chooseOtherTarget() {
        view<View>(R.id.otherRow).performClick()
        assertTrue(view<RadioButton>(R.id.otherRadio).isChecked)
        assertFalse(view<RadioButton>(R.id.usbRadio).isChecked)
    }

    private fun post(status: BackupStatus) {
        BackupStatusLiveData.value = status
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun listsOnlyVisibleNonEmptyFoldersAndAnAddRow() {
        launch()
        // Sorted by title; hidden, empty and Android/ folders are left out.
        val titles = itemTitles()
        assertEquals(string(R.string.backup_add_folder), titles.last())
        assertFalse(titles.any { it == ".hidden" || it == "Empty" || it == "Android" })
        assertEquals(3, titles.size)
        for (rowView in itemRows().dropLast(1)) {
            assertTrue(rowView.findViewById<CheckBox>(R.id.checkBox).isChecked)
            assertFalse(rowView.findViewById<View>(R.id.removeButton).isVisible())
        }
    }

    @Test
    fun uncheckingAFolderExcludesItAndCheckingBringsItBack() {
        launch()
        val dcim = File(storage, "DCIM").path
        // Sorted by title, DCIM ("DCIM" or its localized title) comes before Music.
        val dcimRow = itemRows().first()
        dcimRow.performClick()
        assertEquals(setOf(dcim), Settings.BACKUP_EXCLUDED.valueCompat)
        assertFalse(dcimRow.findViewById<CheckBox>(R.id.checkBox).isChecked)
        dcimRow.performClick()
        assertEquals(emptySet<String>(), Settings.BACKUP_EXCLUDED.valueCompat)
    }

    @Test
    fun excludedFolderStaysUncheckedOnNextVisit() {
        Settings.BACKUP_EXCLUDED.putValue(setOf(File(storage, "Music").path))
        launch()
        val checked = itemRows().dropLast(1).map { it.findViewById<CheckBox>(R.id.checkBox).isChecked }
        assertEquals(listOf(true, false), checked)
    }

    @Test
    fun usbTargetWithoutDriveDoesNotStart() {
        launch()
        assertTrue(view<RadioButton>(R.id.usbRadio).isChecked)
        assertEquals(string(R.string.backup_target_usb_waiting), text(R.id.usbSummary))
        view<View>(R.id.startButton).performClick()
        assertTrue(view<View>(R.id.errorText).isVisible())
        assertEquals(string(R.string.backup_target_usb_missing_error), text(R.id.errorText))
        assertNull(nextStartedActivity())
        // Choosing another target clears the error.
        chooseOtherTarget()
        assertFalse(view<View>(R.id.errorText).isVisible())
    }

    @Test
    fun nothingSelectedDoesNotStart() {
        launch()
        chooseOtherTarget()
        for (rowView in itemRows().dropLast(1)) {
            rowView.performClick()
        }
        view<View>(R.id.startButton).performClick()
        assertEquals(string(R.string.backup_content_empty_error), text(R.id.errorText))
        assertNull(nextStartedActivity())
    }

    @Test
    fun withoutEncryptionTheFilePickerOpensForAZip() {
        launch()
        chooseOtherTarget()
        assertFalse(view<View>(R.id.passwordFields).isVisible())
        view<View>(R.id.startButton).performClick()
        val intent = nextStartedActivity()!!
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, intent.action)
        assertEquals("application/zip", intent.type)
        val title = intent.getStringExtra(Intent.EXTRA_TITLE)!!
        assertTrue(title, title.startsWith(string(R.string.app_name) + "-Backup-") && title.endsWith(".zip"))
    }

    @Test
    fun passwordMustBeLongEnoughAndRepeatedExactly() {
        launch()
        chooseOtherTarget()
        view<View>(R.id.encryptRow).performClick()
        assertTrue(view<SwitchCompat>(R.id.switchWidget).isChecked)
        assertTrue(view<View>(R.id.passwordFields).isVisible())
        val password = view<EditText>(R.id.passwordEdit)
        val repeat = view<EditText>(R.id.passwordRepeatEdit)

        password.setText("short")
        view<View>(R.id.startButton).performClick()
        assertEquals(string(R.string.backup_password_short_error), view<TextInputLayout>(R.id.passwordLayout).error)
        assertNull(nextStartedActivity())

        password.setText("long enough")
        repeat.setText("long enougH")
        view<View>(R.id.startButton).performClick()
        assertNull(view<TextInputLayout>(R.id.passwordLayout).error)
        assertEquals(
            string(R.string.backup_password_mismatch_error), view<TextInputLayout>(R.id.passwordRepeatLayout).error
        )
        assertNull(nextStartedActivity())

        // Typing clears the old error.
        repeat.setText("long enough")
        assertNull(view<TextInputLayout>(R.id.passwordRepeatLayout).error)
        view<View>(R.id.startButton).performClick()
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, nextStartedActivity()?.action)

        // Switching encryption off hides the fields again.
        view<View>(R.id.encryptRow).performClick()
        assertFalse(view<View>(R.id.passwordFields).isVisible())
    }

    @Test
    fun pickedTargetStartsTheBackupOfTheCheckedFolders() {
        launch()
        chooseOtherTarget()
        view<View>(R.id.startButton).performClick()
        val request = shadowOf(activity).nextStartedActivityForResult!!
        val target = Uri.parse("content://com.example.documents/document/backup.zip")
        shadowOf(activity).receiveResult(request.intent, Activity.RESULT_OK, Intent().setData(target))
        idleMainUntil { BackupStatusLiveData.value is BackupStatus.Running }
        shadowOf(Looper.getMainLooper()).idle()
        val status = BackupStatusLiveData.value
        assertTrue("$status", status is BackupStatus.Running)
        assertEquals(-1, (status as BackupStatus.Running).progress)
        assertEquals(FileJobService::class.java.name, shadowOf(activity.application).nextStartedService?.component?.className)
        // The status view replaces the form at once.
        assertFalse(view<View>(R.id.formView).isVisible())
        assertTrue(view<View>(R.id.statusView).isVisible())
    }

    @Test
    fun cancelledPickerStartsNothing() {
        launch()
        chooseOtherTarget()
        view<View>(R.id.startButton).performClick()
        val request = shadowOf(activity).nextStartedActivityForResult!!
        shadowOf(activity).receiveResult(request.intent, Activity.RESULT_CANCELED, null)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(BackupStatusLiveData.value is BackupStatus.Idle)
        assertNull(shadowOf(activity.application).nextStartedService)
    }

    @Test
    fun pickedTargetForAnInvalidFormStartsNoBackup() {
        launch()
        chooseOtherTarget()
        view<View>(R.id.startButton).performClick()
        val request = shadowOf(activity).nextStartedActivityForResult!!
        // The user unchecked every folder while the picker was open.
        for (rowView in itemRows().dropLast(1)) {
            rowView.performClick()
        }
        shadowOf(activity).receiveResult(
            request.intent, Activity.RESULT_OK, Intent().setData(Uri.parse("content://x/document/1"))
        )
        idleMainUntil { text(R.id.errorText).isNotEmpty() }
        assertTrue(BackupStatusLiveData.value is BackupStatus.Idle)
        assertEquals(string(R.string.backup_content_empty_error), text(R.id.errorText))
    }

    @Test
    fun userFolderCanBeRemovedAndTheRemovalUndone() {
        val extra = File(storage, "DCIM/Trip").apply { mkdirs() }
        File(extra, "x.jpg").writeText("x")
        val outside = File(storage, "Music").path
        Settings.BACKUP_EXTRA_FOLDERS.putValue(setOf(extra.path, outside, File(storage, "gone").path))
        Settings.BACKUP_EXCLUDED.putValue(setOf(extra.path))
        launch()
        // A top-level folder is listed once, a missing one not at all.
        assertEquals(4, itemTitles().size)
        val tripRow = row("Trip")
        assertEquals("DCIM/Trip", tripRow.findViewById<TextView>(R.id.summaryText).text.toString())
        assertFalse(tripRow.findViewById<CheckBox>(R.id.checkBox).isChecked)
        val remove = tripRow.findViewById<View>(R.id.removeButton)
        assertTrue(remove.isVisible())
        assertEquals(string(R.string.backup_remove_folder_format, "Trip"), remove.contentDescription)

        remove.performClick()
        idleMainUntil { "Trip" !in itemTitles() }
        assertFalse(extra.path in Settings.BACKUP_EXTRA_FOLDERS.valueCompat)
        assertFalse(extra.path in Settings.BACKUP_EXCLUDED.valueCompat)
        // Its files stay where they are.
        assertTrue(File(extra, "x.jpg").isFile)

        activity.window.decorView.findViewById<Button>(com.google.android.material.R.id.snackbar_action)
            .performClick()
        idleMainUntil { "Trip" in itemTitles() }
        assertTrue(extra.path in Settings.BACKUP_EXTRA_FOLDERS.valueCompat)
        // Undo also puts back that it was left out.
        assertTrue(extra.path in Settings.BACKUP_EXCLUDED.valueCompat)
    }

    @Test
    fun restoreRowOpensAZipAndChecksIt() {
        launch()
        view<View>(R.id.restoreRow).performClick()
        val request = shadowOf(activity).nextStartedActivityForResult!!
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, request.intent.action)
        assertEquals("application/zip", request.intent.type)
        val source = Uri.parse("content://x/document/backup.zip")
        shadowOf(activity).receiveResult(request.intent, Activity.RESULT_OK, Intent().setData(source))
        shadowOf(Looper.getMainLooper()).idle()
        val status = BackupStatusLiveData.value as BackupStatus.RestoreChecking
        assertEquals(source, status.source)
        assertEquals(string(R.string.restore_checking_title), text(R.id.statusTitle))
        assertTrue(view<CircularProgressIndicator>(R.id.progress).isIndeterminate)
    }

    @Test
    fun runningShowsProgressAndCancelsOnlyOnce() {
        launch()
        post(BackupStatus.Running(7001, -1, null))
        assertEquals(string(R.string.backup_running_title), text(R.id.statusTitle))
        assertEquals(string(R.string.backup_counting), text(R.id.statusMessage))
        assertTrue(view<CircularProgressIndicator>(R.id.progress).isIndeterminate)
        assertFalse(view<View>(R.id.percentText).isVisible())
        assertFalse(view<View>(R.id.statusIcon).isVisible())

        post(BackupStatus.Running(7001, 42, "DCIM/a.jpg"))
        assertEquals("DCIM/a.jpg", text(R.id.statusMessage))
        assertFalse(view<CircularProgressIndicator>(R.id.progress).isIndeterminate)
        assertEquals(42, view<CircularProgressIndicator>(R.id.progress).progress)
        assertTrue(text(R.id.percentText).startsWith("42"))

        val cancel = view<Button>(R.id.cancelButton)
        assertTrue(cancel.isVisible() && cancel.isEnabled)
        cancel.performClick()
        assertFalse(cancel.isEnabled)
        // Progress of the cancelled job keeps the button off; the status stays until the job reports back.
        post(BackupStatus.Running(7001, 43, "DCIM/b.jpg"))
        assertFalse(view<Button>(R.id.cancelButton).isEnabled)
        assertTrue(BackupStatusLiveData.value is BackupStatus.Running)
        // A new job can be cancelled again.
        post(BackupStatus.Running(7002, 1, null))
        assertTrue(view<Button>(R.id.cancelButton).isEnabled)
    }

    @Test
    fun doneListsAtMostFiveSkippedFilesAndFinishes() {
        launch()
        post(BackupStatus.Done(12, 2048, emptyList()))
        assertEquals(string(R.string.backup_done_toast), text(R.id.statusTitle))
        assertEquals(string(R.string.backup_done_restore_hint), text(R.id.statusDetail))
        assertTrue(text(R.id.statusMessage).startsWith("12 files backed up"))

        val skipped = (1..7).map { "file$it.jpg" }
        post(BackupStatus.Done(5, 10, skipped))
        val detail = text(R.id.statusDetail)
        assertTrue(detail, detail.contains("file5.jpg") && !detail.contains("file6.jpg") && detail.endsWith("…"))
        assertTrue(detail.startsWith("7 files"))

        view<Button>(R.id.statusButton).performClick()
        assertTrue(BackupStatusLiveData.value is BackupStatus.Idle)
        assertTrue(activity.isFinishing)
    }

    @Test
    fun failedExplainsTheCauseAndRetryReturnsToTheForm() {
        launch()
        post(BackupStatus.Failed(null, false))
        assertEquals(string(R.string.backup_failed_title), text(R.id.statusTitle))
        assertEquals(string(R.string.backup_failed_empty), text(R.id.statusMessage))
        assertFalse(view<View>(R.id.statusDetail).isVisible())

        post(BackupStatus.Failed("No space left", true))
        assertEquals(string(R.string.backup_failed_large), text(R.id.statusMessage))
        assertEquals("No space left", text(R.id.statusDetail))

        post(BackupStatus.Failed("EIO", false))
        assertEquals(string(R.string.backup_failed_message), text(R.id.statusMessage))

        post(BackupStatus.Failed("EIO", false, "Known cause"))
        assertEquals("Known cause", text(R.id.statusMessage))

        view<Button>(R.id.statusButton).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(BackupStatusLiveData.value is BackupStatus.Idle)
        assertTrue(view<View>(R.id.formView).isVisible())
        assertFalse(view<View>(R.id.statusView).isVisible())
    }

    @Test
    fun checkingCanBeCancelledOnce() {
        launch()
        post(BackupStatus.RestoreChecking(8001, Uri.parse("content://x/1")))
        val cancel = view<Button>(R.id.cancelButton)
        assertEquals(string(R.string.restore_cancel_action), cancel.text.toString())
        cancel.performClick()
        assertFalse(cancel.isEnabled)
        post(BackupStatus.RestoreChecking(8001, Uri.parse("content://x/1")))
        assertFalse(view<Button>(R.id.cancelButton).isEnabled)
    }

    private fun passwordDialog(): AlertDialog = ShadowDialog.getLatestDialog() as AlertDialog

    @Test
    fun passwordDialogRefusesAnEmptyPasswordAndChecksAgainWithOne() {
        launch()
        val source = Uri.parse("content://x/document/enc.zip")
        post(BackupStatus.RestoreNeedsPassword(source))
        assertEquals(string(R.string.restore_password_title), text(R.id.statusTitle))
        val dialog = passwordDialog()
        assertTrue(dialog.isShowing)
        // A second post of the same state does not stack a second dialog.
        post(BackupStatus.RestoreNeedsPassword(source))
        assertTrue(passwordDialog() === dialog)

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        assertTrue(dialog.isShowing)
        assertEquals(
            string(R.string.restore_password_empty_error),
            dialog.findViewById<TextInputLayout>(R.id.passwordLayout)!!.error
        )
        assertTrue(BackupStatusLiveData.value is BackupStatus.RestoreNeedsPassword)

        dialog.findViewById<EditText>(R.id.passwordEdit)!!.setText("secret")
        assertNull(dialog.findViewById<TextInputLayout>(R.id.passwordLayout)!!.error)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(dialog.isShowing)
        assertEquals(source, (BackupStatusLiveData.value as BackupStatus.RestoreChecking).source)
    }

    // The keyboard's Done key checks the password like the button: a floating keyboard covered the button (Tab
    // S9 Ultra landscape, 15.12.2026).
    @Test
    fun passwordDialogChecksOnTheKeyboardsDoneKey() {
        launch()
        val source = Uri.parse("content://x/document/enc.zip")
        post(BackupStatus.RestoreNeedsPassword(source))
        val dialog = passwordDialog()
        val edit = dialog.findViewById<EditText>(R.id.passwordEdit)!!
        edit.setText("secret")
        edit.onEditorAction(EditorInfo.IME_ACTION_DONE)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(dialog.isShowing)
        assertEquals(source, (BackupStatusLiveData.value as BackupStatus.RestoreChecking).source)
    }

    @Test
    fun cancellingThePasswordDialogGoesBackToTheForm() {
        launch()
        post(BackupStatus.RestoreNeedsPassword(Uri.parse("content://x/1")))
        passwordDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(BackupStatusLiveData.value is BackupStatus.Idle)

        post(BackupStatus.RestoreNeedsPassword(Uri.parse("content://x/2")))
        passwordDialog().cancel()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(BackupStatusLiveData.value is BackupStatus.Idle)
    }

    @Test
    fun previewNamesTheVaultFilesThatStayOutAndConfirmStartsTheRestore() {
        launch()
        val source = Uri.parse("content://x/document/b.zip")
        post(BackupStatus.RestorePreview(source, "pw", 3, 4096, 2))
        assertEquals(string(R.string.restore_preview_title), text(R.id.statusTitle))
        assertTrue(text(R.id.statusMessage).startsWith("3 files"))
        val detail = text(R.id.statusDetail)
        assertTrue(detail.contains(string(R.string.restore_conflict_rule)))
        assertTrue(detail.contains(storage.path))
        assertTrue(detail.contains("2 vault files"))

        post(BackupStatus.RestorePreview(source, null, 1, 1, 0))
        assertFalse(text(R.id.statusDetail).contains("vault"))

        view<Button>(R.id.statusButton).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val running = BackupStatusLiveData.value as BackupStatus.RestoreRunning
        assertEquals(0, running.progress)
        assertEquals(string(R.string.restore_running_title), text(R.id.statusTitle))
        assertEquals(string(R.string.backup_counting), text(R.id.statusMessage))
    }

    @Test
    fun previewChooseAnotherOpensThePickerAgain() {
        launch()
        post(BackupStatus.RestorePreview(Uri.parse("content://x/1"), null, 1, 1, 0))
        view<Button>(R.id.cancelButton).performClick()
        assertTrue(BackupStatusLiveData.value is BackupStatus.Idle)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, nextStartedActivity()?.action)
    }

    @Test
    fun restoreRunningCancelsOnlyOnce() {
        launch()
        post(BackupStatus.RestoreRunning(9001, 50, "Music/b.mp3"))
        assertEquals("Music/b.mp3", text(R.id.statusMessage))
        view<Button>(R.id.cancelButton).performClick()
        post(BackupStatus.RestoreRunning(9001, 51, "Music/c.mp3"))
        assertFalse(view<Button>(R.id.cancelButton).isEnabled)
    }

    @Test
    fun restoreDoneTellsSkippedAndFailedFilesApart() {
        launch()
        post(BackupStatus.RestoreDone(5, 0, 0, 0))
        assertEquals(string(R.string.restore_done_title), text(R.id.statusTitle))
        assertEquals(string(R.string.restore_counts_format, 5, 0, 0), text(R.id.statusMessage))
        assertFalse(view<View>(R.id.statusDetail).isVisible())

        post(BackupStatus.RestoreDone(5, 2, 1, 1))
        assertEquals(string(R.string.restore_done_with_problems_title), text(R.id.statusTitle))
        val detail = text(R.id.statusDetail)
        assertTrue(detail.contains(string(R.string.restore_done_detail)))
        assertTrue(detail.contains(string(R.string.restore_done_failed_detail)))
        assertTrue(detail.contains("1 vault file"))

        view<Button>(R.id.statusButton).performClick()
        assertTrue(BackupStatusLiveData.value is BackupStatus.Idle)
    }

    @Test
    fun restoreFailedOffersThePasswordAgainOnlyWhenItWasThePassword() {
        launch()
        val source = Uri.parse("content://x/enc.zip")
        post(BackupStatus.RestoreFailed(source, true, "Wrong password", 1, 2, 3, 0))
        assertEquals(string(R.string.restore_failed_title), text(R.id.statusTitle))
        assertEquals("Wrong password", text(R.id.statusMessage))
        assertEquals(string(R.string.restore_counts_format, 1, 2, 3), text(R.id.statusDetail))
        val button = view<Button>(R.id.statusButton)
        assertEquals(string(R.string.restore_retry_password_action), button.text.toString())
        button.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(source, (BackupStatusLiveData.value as BackupStatus.RestoreNeedsPassword).source)
        passwordDialog().dismiss()

        post(BackupStatus.RestoreFailed(null, true, "Damaged", vaultSkipped = 1))
        assertEquals(string(R.string.restore_choose_another_action), text(R.id.statusButton))
        assertTrue(text(R.id.statusDetail).contains("1 vault file"))
        view<Button>(R.id.statusButton).performClick()
        assertTrue(BackupStatusLiveData.value is BackupStatus.Idle)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, nextStartedActivity()?.action)
    }

    @Test
    fun pendingTargetSurvivesRecreation() {
        launch()
        chooseOtherTarget()
        view<View>(R.id.startButton).performClick()
        val request = shadowOf(activity).nextStartedActivityForResult!!
        // The picker result arrives in a recreated screen (rotation while it was open).
        controller.recreate()
        idleMainUntil { itemTitles().isNotEmpty() }
        chooseOtherTarget()
        shadowOf(activity).receiveResult(
            request.intent, Activity.RESULT_OK, Intent().setData(Uri.parse("content://x/document/2"))
        )
        idleMainUntil { BackupStatusLiveData.value is BackupStatus.Running }
        assertNotNull(shadowOf(activity.application).nextStartedService)
    }

    @Test
    fun includedVaultForcesEncryptionAndRequiresItsAppPin() {
        val vaultEntry = Vault.store.add("/storage/emulated/0/a.jpg", "secret".byteInputStream())
        try {
            File(application.noBackupFilesDir, "vault").mkdirs()
            launch()
            val vaultRow = itemRows().first()
            assertEquals(string(R.string.navigation_vault), vaultRow.findViewById<TextView>(R.id.titleText).text)
            assertTrue(vaultRow.findViewById<TextView>(R.id.summaryText).text.startsWith("1 file"))
            val encrypt = view<SwitchCompat>(R.id.switchWidget)
            assertTrue(encrypt.isChecked)
            assertFalse(encrypt.isEnabled)
            assertFalse(view<View>(R.id.encryptRow).isEnabled)
            assertEquals(string(R.string.backup_encrypt_vault_summary), text(R.id.encryptSummary))
            assertTrue(view<View>(R.id.passwordFields).isVisible())

            chooseOtherTarget()
            view<EditText>(R.id.passwordEdit).setText("long enough")
            view<EditText>(R.id.passwordRepeatEdit).setText("long enough")
            view<View>(R.id.startButton).performClick()
            // The PIN is set up in Private storage before backing up its contents.
            assertEquals(VaultActivity::class.java.name, nextStartedActivity()!!.component!!.className)

            // Leaving the vault out lets the user switch encryption off again.
            vaultRow.performClick()
            assertTrue(view<View>(R.id.encryptRow).isEnabled)
            assertEquals(string(R.string.backup_encrypt_summary), text(R.id.encryptSummary))
            assertTrue(Settings.BACKUP_EXCLUDED.valueCompat.contains("vault"))
        } finally {
            Vault.store.delete(vaultEntry)
        }
    }

    private fun View.isVisible(): Boolean = visibility == View.VISIBLE
}
