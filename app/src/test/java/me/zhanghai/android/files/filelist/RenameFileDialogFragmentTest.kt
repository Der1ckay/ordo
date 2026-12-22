/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import android.content.DialogInterface
import android.os.Looper
import android.os.Parcelable
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.google.android.material.textfield.TextInputLayout
import java.text.Collator
import java8.nio.file.Paths
import java8.nio.file.attribute.BasicFileAttributes
import java8.nio.file.attribute.FileTime
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/** Rename dialog: prefilled name, base-name selection, validation, and renameFile callback. */
@RunWith(RobolectricTestRunner::class)
class RenameFileDialogFragmentTest {
    private lateinit var controller: ActivityController<AppCompatActivity>

    @Before
    fun setUp() {
        useRobolectricApplication()
        Host.reset()
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) {
            controller.pause().stop().destroy()
        }
        Host.reset()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun host(): Host =
        controller.get().supportFragmentManager.findFragmentByTag(HOST_TAG) as Host

    private fun show(file: FileItem, existing: Set<String> = emptySet()): AlertDialog {
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles)
        val activity = controller.setup().get()
        val host = Host().also { it.existingNames = existing }
        activity.supportFragmentManager.beginTransaction()
            .add(android.R.id.content, host, HOST_TAG)
            .commitNow()
        RenameFileDialogFragment.show(file, host)
        idle()
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun AlertDialog.nameEdit(): EditText = findViewById(R.id.nameEdit)!!

    private fun AlertDialog.nameLayout(): TextInputLayout = findViewById(R.id.nameLayout)!!

    private fun AlertDialog.titleText(): String =
        findViewById<TextView>(androidx.appcompat.R.id.alertTitle)!!.text.toString()

    private fun AlertDialog.clickOk() {
        getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()
    }

    @Test
    fun prefillsNameAndSelectsBaseNameForAFile() {
        val dialog = show(fileItem("/storage/emulated/0/photo.jpg"))
        assertEquals(dialog.context.getString(R.string.rename), dialog.titleText())
        val edit = dialog.nameEdit()
        assertEquals("photo.jpg", edit.text.toString())
        assertEquals(0, edit.selectionStart)
        assertEquals("photo".length, edit.selectionEnd)
    }

    @Test
    fun directorySelectsFullName() {
        val dialog = show(fileItem("/storage/emulated/0/Vacation", directory = true))
        val edit = dialog.nameEdit()
        assertEquals("Vacation", edit.text.toString())
        assertEquals(0, edit.selectionStart)
        assertEquals("Vacation".length, edit.selectionEnd)
    }

    @Test
    fun unchangedNameDismissesWithoutCallback() {
        val dialog = show(fileItem("/storage/emulated/0/photo.jpg"))
        dialog.clickOk()
        assertNull(Host.renamed)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun emptyInvalidDuplicateAndTooLongNamesStayOpenWithErrors() {
        val dialog = show(fileItem("/storage/emulated/0/photo.jpg"), existing = setOf("taken.txt"))
        val edit = dialog.nameEdit()
        val layout = dialog.nameLayout()

        edit.setText("   ")
        dialog.clickOk()
        assertEquals(dialog.context.getString(R.string.file_name_error_empty), layout.error)
        assertTrue(dialog.isShowing)

        edit.setText("bad/name")
        dialog.clickOk()
        assertEquals(dialog.context.getString(R.string.file_name_error_invalid), layout.error)

        edit.setText("taken.txt")
        dialog.clickOk()
        assertEquals(dialog.context.getString(R.string.file_name_error_already_exists), layout.error)

        edit.setText("a".repeat(256))
        dialog.clickOk()
        assertEquals(dialog.context.getString(R.string.file_name_error_invalid), layout.error)
        assertNull(Host.renamed)
        assertTrue(dialog.isShowing)
    }

    @Test
    fun validNewNameCallsRenameFileAndDismisses() {
        val file = fileItem("/storage/emulated/0/photo.jpg")
        val dialog = show(file)
        dialog.nameEdit().setText("renamed.jpg")
        dialog.clickOk()
        assertEquals(file.path, Host.renamed!!.first.path)
        assertEquals("renamed.jpg", Host.renamed!!.second)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun cancelDoesNotRename() {
        val dialog = show(fileItem("/storage/emulated/0/photo.jpg"))
        dialog.nameEdit().setText("other.jpg")
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        idle()
        assertNull(Host.renamed)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun recreationKeepsEditedNameAndStillRenames() {
        val file = fileItem("/storage/emulated/0/photo.jpg")
        show(file).nameEdit().setText("after-rotate.jpg")
        controller.recreate()
        idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals("after-rotate.jpg", dialog.nameEdit().text.toString())
        dialog.clickOk()
        assertEquals("after-rotate.jpg", Host.renamed!!.second)
        assertEquals(file.path, Host.renamed!!.first.path)
        assertTrue(host().isAdded)
    }

    class Host : Fragment(), RenameFileDialogFragment.Listener {
        var existingNames: Set<String> = emptySet()

        override fun hasFileWithName(name: String): Boolean = name in existingNames

        override fun renameFile(file: FileItem, newName: String) {
            renamed = file to newName
        }

        companion object {
            var renamed: Pair<FileItem, String>? = null

            fun reset() {
                renamed = null
            }
        }
    }

    @Parcelize
    private data class TestFileAttributes(
        private val directory: Boolean
    ) : BasicFileAttributes, Parcelable {
        override fun lastModifiedTime(): FileTime = FileTime.fromMillis(0)
        override fun lastAccessTime(): FileTime = lastModifiedTime()
        override fun creationTime(): FileTime = lastModifiedTime()
        override fun isRegularFile(): Boolean = !directory
        override fun isDirectory(): Boolean = directory
        override fun isSymbolicLink(): Boolean = false
        override fun isOther(): Boolean = false
        override fun size(): Long = 1L
        override fun fileKey(): Any? = null
    }

    private fun fileItem(path: String, directory: Boolean = false): FileItem {
        val parsed = Paths.get(path)
        val name = parsed.fileName.toString()
        return FileItem(
            parsed, Collator.getInstance().getCollationKeyForFileName(name),
            TestFileAttributes(directory), null, null, false, MimeType.GENERIC
        )
    }

    companion object {
        private const val HOST_TAG = "rename-host"
    }
}
