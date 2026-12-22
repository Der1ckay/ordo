/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import android.content.DialogInterface
import android.os.Looper
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import java.io.File
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.loadFileItem
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.createIntent
import me.zhanghai.android.files.util.putArgs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog

/** The answer a job gets is the button the user pressed, with "apply to all" only where it was offered. */
@RunWith(RobolectricTestRunner::class)
class FileJobDialogTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val fs = NioTestFileSystem()

    private val answers = mutableListOf<List<Any?>>()

    @Before
    fun setUp() {
        useRobolectricApplication()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun errorDialog(showAll: Boolean): AlertDialog {
        val intent = FileJobErrorDialogActivity::class.createIntent().putArgs(
            FileJobErrorDialogFragment.Args(
                "Title", "Message", null, showAll, "Retry", "Skip", "Cancel"
            ) { action, all -> answers += listOf(action, all) }
        )
        Robolectric.buildActivity(FileJobErrorDialogActivity::class.java, intent).setup()
        idle()
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun item(name: String, directory: Boolean): FileItem {
        val file = File(folder.root, name)
        if (directory) file.mkdirs() else file.apply { parentFile!!.mkdirs() }.writeText(name)
        return fs.path(file).loadFileItem()
    }

    private fun conflictDialog(source: FileItem, target: FileItem): AlertDialog {
        val intent = FileJobConflictDialogActivity::class.createIntent().putArgs(
            FileJobConflictDialogFragment.Args(source, target, CopyMoveType.COPY) { action, name, all ->
                answers += listOf(action, name, all)
            }
        )
        Robolectric.buildActivity(FileJobConflictDialogActivity::class.java, intent).setup()
        idle()
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun AlertDialog.click(which: Int) {
        getButton(which).performClick()
        idle()
    }

    private fun AlertDialog.check(): CheckBox = findViewById<CheckBox>(R.id.allCheck)!!

    @Test
    fun errorButtonsAnswerWithTheirActionAndTheAllCheck() {
        errorDialog(showAll = true).apply {
            check().isChecked = true
            click(DialogInterface.BUTTON_NEGATIVE)
        }
        errorDialog(showAll = true).click(DialogInterface.BUTTON_POSITIVE)
        errorDialog(showAll = false).apply {
            assertEquals(View.GONE, check().visibility)
            click(DialogInterface.BUTTON_NEUTRAL)
        }

        assertEquals(
            listOf(
                listOf(FileJobErrorAction.NEGATIVE, true), listOf(FileJobErrorAction.POSITIVE, false),
                listOf(FileJobErrorAction.NEUTRAL, false)
            ),
            answers
        )
    }

    @Test
    fun errorDialogDismissedAnswersCanceledOnce() {
        errorDialog(showAll = true).apply {
            check().isChecked = true
            cancel()
        }
        idle()

        assertEquals(listOf(listOf(FileJobErrorAction.CANCELED, false)), answers)
    }

    @Test
    fun fileOverFileOffersReplaceForAll() {
        val source = item("src/a.txt", false)
        val target = item("target/a.txt", false)
        conflictDialog(source, target).apply {
            assertEquals(
                context.getString(R.string.file_job_replace_title_format, "a.txt"),
                FileJobConflictDialogFragment.getTitle(source, target, context)
            )
            assertEquals(context.getString(R.string.replace), getButton(DialogInterface.BUTTON_POSITIVE).text)
            check().isChecked = true
            click(DialogInterface.BUTTON_POSITIVE)
        }

        assertEquals(listOf(listOf(FileJobConflictAction.MERGE_OR_REPLACE, null, true)), answers)
    }

    @Test
    fun folderOverFolderOffersMerge() {
        conflictDialog(item("src/album", true), item("target/album", true)).apply {
            assertEquals(context.getString(R.string.merge), getButton(DialogInterface.BUTTON_POSITIVE).text)
            click(DialogInterface.BUTTON_POSITIVE)
        }

        assertEquals(listOf(listOf(FileJobConflictAction.MERGE_OR_REPLACE, null, false)), answers)
    }

    @Test
    fun aNewNameRenamesAndIsNeverForAll() {
        conflictDialog(item("src/a.txt", false), item("target/a.txt", false)).apply {
            check().isChecked = true
            findViewById<EditText>(R.id.nameEdit)!!.setText("b.txt")
            assertFalse(check().isEnabled)
            assertFalse(check().isChecked)
            assertEquals(context.getString(R.string.rename), getButton(DialogInterface.BUTTON_POSITIVE).text)
            click(DialogInterface.BUTTON_POSITIVE)
        }

        assertEquals(listOf(listOf(FileJobConflictAction.RENAME, "b.txt", false)), answers)
    }

    @Test
    fun anInvalidOrUnchangedNameDoesNotRename() {
        conflictDialog(item("src/a.txt", false), item("target/a.txt", false)).apply {
            val name = findViewById<EditText>(R.id.nameEdit)!!
            name.setText("x/y")
            assertEquals(context.getString(R.string.replace), getButton(DialogInterface.BUTTON_POSITIVE).text)
            name.setText("a.txt")
            assertTrue(check().isEnabled)
            click(DialogInterface.BUTTON_POSITIVE)
        }

        assertEquals(listOf(listOf(FileJobConflictAction.MERGE_OR_REPLACE, null, false)), answers)
    }

    @Test
    fun fileOverFolderCanOnlyBeRenamed() {
        conflictDialog(item("src/a", false), item("target/a", true)).apply {
            val positive = getButton(DialogInterface.BUTTON_POSITIVE)
            assertFalse(positive.isEnabled)
            findViewById<EditText>(R.id.nameEdit)!!.setText("a.txt")
            assertTrue(positive.isEnabled)
            findViewById<EditText>(R.id.nameEdit)!!.setText("a")
            assertFalse(positive.isEnabled)
            click(DialogInterface.BUTTON_NEGATIVE)
        }

        assertEquals(listOf(listOf(FileJobConflictAction.SKIP, null, false)), answers)
    }

    @Test
    fun errorDialogKeepsTheAllCheckWhenRecreatedAndAnswersOnceWhenClosed() {
        val intent = FileJobErrorDialogActivity::class.createIntent().putArgs(
            FileJobErrorDialogFragment.Args(
                "Title", "Message", null, true, "Retry", "Skip", "Cancel"
            ) { action, all -> answers += listOf(action, all) }
        )
        val controller = Robolectric.buildActivity(FileJobErrorDialogActivity::class.java, intent).setup()
        idle()
        (ShadowDialog.getLatestDialog() as AlertDialog).check().isChecked = true

        controller.recreate()
        idle()
        assertTrue((ShadowDialog.getLatestDialog() as AlertDialog).check().isChecked)
        assertEquals(emptyList<Any>(), answers)

        // Leaving without a button (e.g. the task is removed) still lets the waiting job go on.
        controller.get().finish()
        controller.pause().stop().destroy()
        idle()
        assertEquals(listOf(listOf(FileJobErrorAction.CANCELED, false)), answers)
    }

    @Test
    fun conflictDialogKeepsTheAllCheckWhenRecreatedAndAnswersOnceWhenClosed() {
        val intent = FileJobConflictDialogActivity::class.createIntent().putArgs(
            FileJobConflictDialogFragment.Args(
                item("src/a.txt", false), item("target/a.txt", false), CopyMoveType.COPY
            ) { action, name, all -> answers += listOf(action, name, all) }
        )
        val controller = Robolectric.buildActivity(FileJobConflictDialogActivity::class.java, intent).setup()
        idle()
        (ShadowDialog.getLatestDialog() as AlertDialog).apply {
            check().isChecked = true
            // "New name" opens the name field.
            findViewById<View>(R.id.showNameLayout)!!.performClick()
            assertEquals(View.VISIBLE, findViewById<View>(R.id.nameLayout)!!.visibility)
        }

        controller.recreate()
        idle()
        assertTrue((ShadowDialog.getLatestDialog() as AlertDialog).check().isChecked)

        controller.get().finish()
        controller.pause().stop().destroy()
        idle()
        assertEquals(listOf(listOf(FileJobConflictAction.CANCELED, null, false)), answers)
    }

    @Test
    fun cancelAndDismissAreDifferentAnswers() {
        conflictDialog(item("src/a.txt", false), item("target/a.txt", false))
            .click(DialogInterface.BUTTON_NEUTRAL)
        conflictDialog(item("src/b.txt", false), item("target/b.txt", false)).cancel()
        idle()

        assertEquals(
            listOf(listOf(FileJobConflictAction.CANCEL, null, false), listOf(FileJobConflictAction.CANCELED, null, false)),
            answers
        )
    }
}
