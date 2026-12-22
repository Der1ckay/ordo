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

/** Batch rename: title, live preview, validation, and renameFiles callback. */
@RunWith(RobolectricTestRunner::class)
class BatchRenameDialogFragmentTest {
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

    private fun show(
        files: List<FileItem>,
        existing: List<String> = files.map { it.name }
    ): AlertDialog {
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles)
        val activity = controller.setup().get()
        val host = Host().also { it.existingNames = existing }
        activity.supportFragmentManager.beginTransaction()
            .add(android.R.id.content, host, HOST_TAG)
            .commitNow()
        BatchRenameDialogFragment.show(FileItemSet().apply { addAll(files) }, host)
        idle()
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun AlertDialog.patternEdit(): EditText = findViewById(R.id.patternEdit)!!

    private fun AlertDialog.patternLayout(): TextInputLayout = findViewById(R.id.patternLayout)!!

    private fun AlertDialog.preview(): String =
        findViewById<TextView>(R.id.previewText)!!.text.toString()

    private fun AlertDialog.titleText(): String =
        findViewById<TextView>(androidx.appcompat.R.id.alertTitle)!!.text.toString()

    private fun AlertDialog.clickOk() {
        getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()
    }

    @Test
    fun titlePreviewAndDefaultPattern() {
        val files = listOf(
            fileItem("/storage/emulated/0/a.jpg"),
            fileItem("/storage/emulated/0/b.jpg")
        )
        val dialog = show(files)
        assertEquals(
            dialog.context.getString(R.string.batch_rename_title_format, 2),
            dialog.titleText()
        )
        assertEquals(
            dialog.context.getString(R.string.batch_rename_default_pattern),
            dialog.patternEdit().text.toString()
        )
        assertEquals(
            "a.jpg → File_01.jpg\nb.jpg → File_02.jpg",
            dialog.preview()
        )
    }

    @Test
    fun previewTruncatesAfterThreeRows() {
        val files = (1..4).map { fileItem("/storage/emulated/0/f$it.txt") }
        val dialog = show(files)
        dialog.patternEdit().setText("X_{n}")
        idle()
        val preview = dialog.preview()
        assertTrue(preview.endsWith("\n…"))
        assertEquals(3, preview.lines().count { "→" in it })
    }

    @Test
    fun blankPatternDoesNothing() {
        val dialog = show(listOf(fileItem("/storage/emulated/0/a.txt")))
        dialog.patternEdit().setText("   ")
        dialog.clickOk()
        assertNull(Host.renames)
        assertTrue(dialog.isShowing)
    }

    @Test
    fun invalidAndExistingTargetsShowErrors() {
        val files = listOf(
            fileItem("/storage/emulated/0/a.txt"),
            fileItem("/storage/emulated/0/b.txt")
        )
        val dialog = show(files, existing = listOf("a.txt", "b.txt", "out_01.txt"))

        dialog.patternEdit().setText("bad/name_{n}")
        dialog.clickOk()
        assertEquals(
            dialog.context.getString(R.string.file_name_error_invalid),
            dialog.patternLayout().error
        )
        assertTrue(dialog.isShowing)

        dialog.patternEdit().setText("out_{n}")
        dialog.clickOk()
        assertEquals(
            dialog.context.getString(R.string.file_name_error_already_exists),
            dialog.patternLayout().error
        )
        assertNull(Host.renames)
    }

    @Test
    fun validPatternCallsRenameFilesAndDismisses() {
        val files = listOf(
            fileItem("/storage/emulated/0/a.txt"),
            fileItem("/storage/emulated/0/b.txt")
        )
        val dialog = show(files)
        dialog.patternEdit().setText("Trip_{n}")
        dialog.clickOk()
        assertEquals(
            listOf("a.txt" to "Trip_01.txt", "b.txt" to "Trip_02.txt"),
            Host.renames!!.map { it.first.name to it.second }
        )
        assertFalse(dialog.isShowing)
    }

    @Test
    fun cancelDoesNotRename() {
        val dialog = show(listOf(fileItem("/storage/emulated/0/a.txt")))
        dialog.patternEdit().setText("New_{n}")
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        idle()
        assertNull(Host.renames)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun recreationKeepsPatternAndStillRenames() {
        val files = listOf(
            fileItem("/storage/emulated/0/a.txt"),
            fileItem("/storage/emulated/0/b.txt")
        )
        show(files).patternEdit().setText("Keep_{n}")
        controller.recreate()
        idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals("Keep_{n}", dialog.patternEdit().text.toString())
        assertTrue("a.txt → Keep_01.txt" in dialog.preview())
        dialog.clickOk()
        assertEquals(
            listOf("Keep_01.txt", "Keep_02.txt"),
            Host.renames!!.map { it.second }
        )
        assertTrue(host().isAdded)
    }

    class Host : Fragment(), BatchRenameDialogFragment.Listener {
        var existingNames: List<String> = emptyList()

        override fun fileNames(): List<String> = existingNames

        override fun renameFiles(renames: List<Pair<FileItem, String>>) {
            Host.renames = renames
        }

        companion object {
            var renames: List<Pair<FileItem, String>>? = null

            fun reset() {
                renames = null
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
        private const val HOST_TAG = "batch-rename-host"
    }
}
