/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import android.content.DialogInterface
import android.os.Looper
import android.os.Parcelable
import android.view.View
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isGone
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
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.libarchive.Archive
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

/** Create-archive dialog: suggested name, type/password, validation, and archive callback. */
@RunWith(RobolectricTestRunner::class)
class CreateArchiveDialogFragmentTest {
    private lateinit var controller: ActivityController<AppCompatActivity>

    @Before
    fun setUp() {
        useRobolectricApplication()
        Settings.CREATE_ARCHIVE_TYPE.putValue(R.id.zipRadio)
        Host.reset()
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) {
            controller.pause().stop().destroy()
        }
        Host.reset()
        Settings.CREATE_ARCHIVE_TYPE.putValue(R.id.zipRadio)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun host(): Host =
        controller.get().supportFragmentManager.findFragmentByTag(HOST_TAG) as Host

    private fun show(
        files: List<FileItem>,
        existing: Set<String> = emptySet()
    ): AlertDialog {
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles)
        val activity = controller.setup().get()
        val host = Host().also { it.existingNames = existing }
        activity.supportFragmentManager.beginTransaction()
            .add(android.R.id.content, host, HOST_TAG)
            .commitNow()
        CreateArchiveDialogFragment.show(FileItemSet().apply { addAll(files) }, host)
        idle()
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun AlertDialog.nameEdit(): EditText = findViewById(R.id.nameEdit)!!

    private fun AlertDialog.nameLayout(): TextInputLayout = findViewById(R.id.nameLayout)!!

    private fun AlertDialog.passwordEdit(): EditText = findViewById(R.id.passwordEdit)!!

    private fun AlertDialog.passwordLayout(): View = findViewById(R.id.passwordLayout)!!

    private fun AlertDialog.titleText(): String =
        findViewById<TextView>(androidx.appcompat.R.id.alertTitle)!!.text.toString()

    private fun AlertDialog.clickOk() {
        getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()
    }

    @Test
    fun singleFileSuggestsItsNameAndTitleIsCreateArchive() {
        val dialog = show(listOf(fileItem("/storage/emulated/0/Album/shot.jpg")))
        assertEquals(
            dialog.context.getString(R.string.file_create_archive_title),
            dialog.titleText()
        )
        assertEquals("shot.jpg", dialog.nameEdit().text.toString())
        assertFalse(dialog.passwordLayout().isGone)
    }

    @Test
    fun multipleFilesInSameParentSuggestParentName() {
        val dialog = show(
            listOf(
                fileItem("/storage/emulated/0/Vacation/a.jpg"),
                fileItem("/storage/emulated/0/Vacation/b.jpg")
            )
        )
        assertEquals("Vacation", dialog.nameEdit().text.toString())
    }

    @Test
    fun emptyInvalidAndDuplicateNamesStayOpenWithErrors() {
        val dialog = show(
            listOf(fileItem("/storage/emulated/0/a.txt")),
            existing = setOf("a.txt.zip")
        )
        val edit = dialog.nameEdit()
        val layout = dialog.nameLayout()

        edit.setText("")
        dialog.clickOk()
        assertEquals(dialog.context.getString(R.string.file_name_error_empty), layout.error)

        edit.setText("bad/name")
        dialog.clickOk()
        assertEquals(dialog.context.getString(R.string.file_name_error_invalid), layout.error)

        edit.setText("a.txt")
        dialog.clickOk()
        assertEquals(
            dialog.context.getString(R.string.file_name_error_already_exists),
            layout.error
        )
        assertNull(Host.archive)
        assertTrue(dialog.isShowing)
    }

    @Test
    fun zipWithPasswordArchivesAndDismisses() {
        val files = listOf(fileItem("/storage/emulated/0/a.txt"))
        val dialog = show(files)
        dialog.nameEdit().setText("pack")
        dialog.passwordEdit().setText("secret")
        dialog.clickOk()
        val result = Host.archive!!
        assertEquals(listOf("a.txt"), result.files.map { it.name })
        assertEquals("pack.zip", result.name)
        assertEquals(Archive.FORMAT_ZIP, result.format)
        assertEquals(Archive.FILTER_NONE, result.filter)
        assertEquals("secret", result.password)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun emptyZipPasswordIsNull() {
        val dialog = show(listOf(fileItem("/storage/emulated/0/a.txt")))
        dialog.nameEdit().setText("pack")
        dialog.passwordEdit().setText("")
        dialog.clickOk()
        assertNull(Host.archive!!.password)
    }

    @Test
    fun tarXzHidesPasswordAndUsesTarWithXzFilter() {
        val dialog = show(listOf(fileItem("/storage/emulated/0/a.txt")))
        dialog.nameEdit().setText("pack")
        dialog.passwordEdit().setText("ignored")
        dialog.findViewById<RadioGroup>(R.id.typeGroup)!!.check(R.id.tarXzRadio)
        idle()
        assertTrue(dialog.passwordLayout().isGone)
        dialog.clickOk()
        val result = Host.archive!!
        assertEquals("pack.tar.xz", result.name)
        assertEquals(Archive.FORMAT_TAR, result.format)
        assertEquals(Archive.FILTER_XZ, result.filter)
        assertNull(result.password)
    }

    @Test
    fun sevenZArchivesWithoutPassword() {
        val dialog = show(listOf(fileItem("/storage/emulated/0/a.txt")))
        dialog.nameEdit().setText("pack")
        dialog.findViewById<RadioGroup>(R.id.typeGroup)!!.check(R.id.sevenZRadio)
        idle()
        assertTrue(dialog.passwordLayout().isGone)
        dialog.clickOk()
        val result = Host.archive!!
        assertEquals("pack.7z", result.name)
        assertEquals(Archive.FORMAT_7ZIP, result.format)
        assertEquals(Archive.FILTER_NONE, result.filter)
        assertNull(result.password)
    }

    @Test
    fun cancelDoesNotArchive() {
        val dialog = show(listOf(fileItem("/storage/emulated/0/a.txt")))
        dialog.nameEdit().setText("pack")
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        idle()
        assertNull(Host.archive)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun recreationKeepsNameTypeAndPasswordThenArchives() {
        val dialog = show(listOf(fileItem("/storage/emulated/0/a.txt")))
        dialog.nameEdit().setText("kept")
        dialog.passwordEdit().setText("pw")
        controller.recreate()
        idle()
        val restored = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals("kept", restored.nameEdit().text.toString())
        assertEquals("pw", restored.passwordEdit().text.toString())
        assertTrue(restored.findViewById<RadioButton>(R.id.zipRadio)!!.isChecked)
        restored.clickOk()
        assertEquals("kept.zip", Host.archive!!.name)
        assertEquals("pw", Host.archive!!.password)
        assertTrue(host().isAdded)
    }

    class Host : Fragment(), CreateArchiveDialogFragment.Listener {
        var existingNames: Set<String> = emptySet()

        override fun hasFileWithName(name: String): Boolean = name in existingNames

        override fun archive(
            files: FileItemSet,
            name: String,
            format: Int,
            filter: Int,
            password: String?
        ) {
            Host.archive = ArchiveCall(files.toList(), name, format, filter, password)
        }

        companion object {
            var archive: ArchiveCall? = null

            fun reset() {
                archive = null
            }
        }
    }

    data class ArchiveCall(
        val files: List<FileItem>,
        val name: String,
        val format: Int,
        val filter: Int,
        val password: String?
    )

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
        private const val HOST_TAG = "create-archive-host"
    }
}
