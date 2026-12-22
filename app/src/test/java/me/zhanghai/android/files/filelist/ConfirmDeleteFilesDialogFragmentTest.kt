/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import android.content.DialogInterface
import android.os.Looper
import android.os.Parcelable
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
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
import me.zhanghai.android.files.trash.DeleteOffer
import me.zhanghai.android.files.trash.Trash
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

/** Delete confirmation: one/many messages, trash vs permanent buttons, and the listener arguments. */
@RunWith(RobolectricTestRunner::class)
class ConfirmDeleteFilesDialogFragmentTest {
    private lateinit var controller: ActivityController<AppCompatActivity>

    @Before
    fun setUp() {
        useRobolectricApplication()
        Settings.TRASH_ENABLED.putValue(false)
        Settings.TRASH_OFFER_PERMANENT.putValue(true)
        Host.last = null
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) {
            controller.pause().stop().destroy()
        }
        Host.last = null
        Settings.TRASH_ENABLED.putValue(false)
        Settings.TRASH_OFFER_PERMANENT.putValue(true)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun host(): Host =
        controller.get().supportFragmentManager.findFragmentByTag(HOST_TAG) as Host

    private fun show(vararg files: FileItem): AlertDialog {
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles)
        val activity = controller.setup().get()
        val host = Host()
        activity.supportFragmentManager.beginTransaction()
            .add(android.R.id.content, host, HOST_TAG)
            .commitNow()
        ConfirmDeleteFilesDialogFragment.show(fileItemSetOf(*files), host)
        idle()
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun AlertDialog.message(): String =
        findViewById<TextView>(android.R.id.message)!!.text.toString()

    private fun AlertDialog.click(which: Int) {
        getButton(which).performClick()
        idle()
    }

    @Test
    fun permanentDeleteShowsFileAndDirectoryMessages() {
        val fileDialog = show(fileItem("/tmp/note.txt"))
        assertEquals(
            fileDialog.context.getString(R.string.file_delete_message_file_format, "note.txt"),
            fileDialog.message()
        )
        assertEquals(View.GONE, fileDialog.getButton(DialogInterface.BUTTON_NEUTRAL).visibility)
        fileDialog.click(DialogInterface.BUTTON_NEGATIVE)
        assertNull(Host.last)

        val dirDialog = show(fileItem("/tmp/Album", directory = true))
        assertEquals(
            dirDialog.context.getString(R.string.file_delete_message_directory_format, "Album"),
            dirDialog.message()
        )
        dirDialog.click(DialogInterface.BUTTON_POSITIVE)
        assertEquals(true, Host.last!!.second)
        assertEquals(listOf("Album"), Host.last!!.first.map { it.name })
    }

    @Test
    fun permanentDeleteShowsMultipleFileDirectoryAndMixedMessages() {
        val files = show(
            fileItem("/tmp/a.txt"), fileItem("/tmp/b.txt")
        )
        assertEquals(
            files.context.resources.getQuantityString(
                R.plurals.file_delete_message_multiple_files_format, 2, 2
            ),
            files.message()
        )

        val dirs = show(
            fileItem("/tmp/A", directory = true), fileItem("/tmp/B", directory = true)
        )
        assertEquals(
            dirs.context.resources.getQuantityString(
                R.plurals.file_delete_message_multiple_directories_format, 2, 2
            ),
            dirs.message()
        )

        val mixed = show(
            fileItem("/tmp/a.txt"), fileItem("/tmp/Folder", directory = true)
        )
        assertEquals(
            mixed.context.resources.getQuantityString(
                R.plurals.file_delete_message_multiple_mixed_format, 2, 2
            ),
            mixed.message()
        )
        mixed.click(DialogInterface.BUTTON_POSITIVE)
        assertEquals(true, Host.last!!.second)
        assertEquals(2, Host.last!!.first.size)
    }

    @Test
    fun permanentDeleteMentionsUnsupportedTrashWhenTrashIsEnabled() {
        Settings.TRASH_ENABLED.putValue(true)
        val dialog = show(fileItem("/data/local/tmp/secret.bin"))
        val expected =
            dialog.context.getString(R.string.file_delete_message_file_format, "secret.bin") +
                "\n\n" + dialog.context.getString(R.string.trash_not_supported_message)
        assertEquals(expected, dialog.message())
        assertTrue(Trash.isEnabled)
        assertEquals(DeleteOffer.PERMANENT, Trash.deleteOffer(listOf(Paths.get("/data/local/tmp/secret.bin"))))
    }

    @Test
    fun trashOfferMovesWithoutPermanentAndCancelDoesNothing() {
        Settings.TRASH_ENABLED.putValue(true)
        Settings.TRASH_OFFER_PERMANENT.putValue(false)
        val path = "/storage/emulated/0/Download/photo.jpg"
        assertEquals(DeleteOffer.TRASH, Trash.deleteOffer(listOf(Paths.get(path))))

        val dialog = show(fileItem(path))
        assertEquals(
            dialog.context.getString(R.string.trash_move_message_one_format, "photo.jpg"),
            dialog.message()
        )
        assertEquals(
            dialog.context.getString(R.string.trash_move_action),
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).text
        )
        assertEquals(View.GONE, dialog.getButton(DialogInterface.BUTTON_NEUTRAL).visibility)
        dialog.click(DialogInterface.BUTTON_NEGATIVE)
        assertNull(Host.last)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun trashOrPermanentOffersBothActionsWithCorrectPermanentlyFlag() {
        Settings.TRASH_ENABLED.putValue(true)
        Settings.TRASH_OFFER_PERMANENT.putValue(true)
        val one = "/storage/emulated/0/DCIM/a.jpg"
        val two = "/storage/emulated/0/DCIM/b.jpg"
        assertEquals(DeleteOffer.TRASH_OR_PERMANENT, Trash.deleteOffer(listOf(Paths.get(one))))

        show(fileItem(one)).click(DialogInterface.BUTTON_POSITIVE)
        assertEquals(false, Host.last!!.second)
        assertEquals(listOf("a.jpg"), Host.last!!.first.map { it.name })

        Host.last = null
        val many = show(fileItem(one), fileItem(two))
        assertEquals(
            many.context.resources.getQuantityString(
                R.plurals.trash_move_message_multiple_format, 2, 2
            ),
            many.message()
        )
        assertEquals(
            many.context.getString(R.string.trash_delete_permanently_action),
            many.getButton(DialogInterface.BUTTON_NEUTRAL).text
        )
        many.click(DialogInterface.BUTTON_NEUTRAL)
        assertEquals(true, Host.last!!.second)
        assertEquals(setOf("a.jpg", "b.jpg"), Host.last!!.first.map { it.name }.toSet())
    }

    @Test
    fun recreationKeepsMessageAndStillDeletesOnce() {
        Settings.TRASH_ENABLED.putValue(true)
        Settings.TRASH_OFFER_PERMANENT.putValue(true)
        val path = "/storage/emulated/0/Pictures/keep.jpg"
        show(fileItem(path))
        val before = (ShadowDialog.getLatestDialog() as AlertDialog).message()

        controller.recreate()
        idle()
        val after = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(before, after.message())
        assertNull(Host.last)
        after.click(DialogInterface.BUTTON_POSITIVE)
        assertEquals(false, Host.last!!.second)
        assertEquals(listOf("keep.jpg"), Host.last!!.first.map { it.name })
        assertTrue(host().isAdded)
    }

    class Host : Fragment(), ConfirmDeleteFilesDialogFragment.Listener {
        override fun deleteFiles(files: FileItemSet, permanently: Boolean) {
            last = files to permanently
        }

        companion object {
            var last: Pair<FileItemSet, Boolean>? = null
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
        private const val HOST_TAG = "confirm-delete-host"
    }
}
