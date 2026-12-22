/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.trash

import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.Environment
import android.os.Looper
import android.view.View
import android.widget.CheckBox
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.Toolbar
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import io.mockk.unmockkObject
import java.io.File
import me.zhanghai.android.files.R
import me.zhanghai.android.files.filejob.FileJobService
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.idleMainUntil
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
import org.robolectric.fakes.RoboMenuItem
import org.robolectric.shadows.ShadowDialog

/** The trash screen on real trashed files: listing, selection, and which files a delete or restore is about. */
@RunWith(RobolectricTestRunner::class)
class TrashFragmentTest {
    private lateinit var root: String
    private lateinit var controller: ActivityController<TrashActivity>

    private val activity: TrashActivity
        get() = controller.get()

    private val fragment: TrashFragment
        get() = activity.supportFragmentManager.fragments.filterIsInstance<TrashFragment>().single()

    private val viewModel: TrashViewModel
        get() = ViewModelProvider(fragment)[TrashViewModel::class.java]

    private val list: RecyclerView
        get() = fragment.requireView().findViewById(R.id.recyclerView)

    private val application: Application
        get() = activity.application

    @Before
    fun setUp() {
        useRobolectricApplication()
        @Suppress("DEPRECATION")
        root = Environment.getExternalStorageDirectory().path
        File(root).mkdirs()
        TrashStorageTest.mockStorageRoot(root)
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) {
            controller.pause().stop().destroy()
        }
        unmockkObject(Trash)
        File(root, Trash.DIRECTORY_NAME).deleteRecursively()
    }

    private fun trash(relativePath: String, deletedAt: Long, isDirectory: Boolean = false): TrashEntry {
        val originalPath = "$root/$relativePath"
        return TrashEntry("$deletedAt-${relativePath.hashCode().toUInt()}", root, originalPath, deletedAt).also {
            it.file.parentFile!!.mkdirs()
            it.infoFile.parentFile!!.mkdirs()
            if (isDirectory) {
                File(it.file, "inner.bin").apply { parentFile!!.mkdirs() }.writeBytes(ByteArray(2048))
            } else {
                it.file.writeBytes(ByteArray(1024))
            }
            it.infoFile.outputStream().use { out -> Trash.formatInfo(originalPath, deletedAt).store(out, null) }
        }
    }

    private fun launch(expectedCount: Int) {
        controller = Robolectric.buildActivity(TrashActivity::class.java).setup()
        idleMainUntil { viewModel.isLoading.value == false && viewModel.items.value?.size == expectedCount }
        layOut()
    }

    private fun layOut() {
        shadowOf(Looper.getMainLooper()).idle()
        list.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.EXACTLY)
        )
        list.layout(0, 0, 1080, 4000)
    }

    private fun row(position: Int): View = list.findViewHolderForAdapterPosition(position)!!.itemView

    private fun rowName(position: Int): String = row(position).findViewById<TextView>(R.id.nameText).text.toString()

    private fun menuItemVisible(id: Int): Boolean {
        val toolbar = fragment.requireView().findViewById<Toolbar>(R.id.toolbar)
        return toolbar.menu.findItem(id).isVisible
    }

    private fun latestAlertDialog(): AlertDialog = ShadowDialog.getLatestDialog() as AlertDialog

    private fun startedService(): Intent? = shadowOf(application).nextStartedService

    @Test
    fun emptyTrashShowsTheEmptyViewAndNoMenuActions() {
        Settings.TRASH_RETENTION_DAYS.putValue("30")
        launch(0)
        assertTrue(fragment.requireView().findViewById<View>(R.id.emptyView).visibility == View.VISIBLE)
        assertEquals(
            activity.getString(R.string.trash_empty_retention_days, 30),
            fragment.requireView().findViewById<TextView>(R.id.emptyDescription).text.toString()
        )
        assertFalse(menuItemVisible(R.id.action_select_all))
        assertFalse(menuItemVisible(R.id.action_empty))
        assertEquals(activity.getString(R.string.trash_title), activity.title.toString())
    }

    @Test
    fun listShowsNewestFirstWithOriginFolderAndSize() {
        trash("Download/old.pdf", 1_000)
        trash("DCIM/Urlaub", 2_000, isDirectory = true)
        launch(2)
        assertEquals(View.GONE, fragment.requireView().findViewById<View>(R.id.emptyView).visibility)
        assertEquals("Urlaub", rowName(0))
        assertEquals("old.pdf", rowName(1))
        val folderItem = viewModel.items.value!![0]
        assertTrue(folderItem.isDirectory)
        assertEquals(2048L, folderItem.size)
        val description = row(1).findViewById<TextView>(R.id.descriptionText).text.toString()
        // The storage root is left out of the origin.
        assertTrue(description, description.endsWith("\nFrom Download"))
        assertTrue(menuItemVisible(R.id.action_select_all))
        assertTrue(menuItemVisible(R.id.action_empty))
    }

    @Test
    fun tappingSelectsAndUnselects() {
        trash("a.txt", 1_000)
        trash("b.txt", 2_000)
        launch(2)
        row(0).performClick()
        layOut()
        assertEquals(setOf(viewModel.items.value!![0].entry.id), viewModel.selectedIds)
        assertTrue(row(0).findViewById<CheckBox>(R.id.checkBox).isChecked)
        assertEquals(activity.getString(R.string.trash_selected_format, 1), activity.title.toString())
        assertEquals(View.VISIBLE, fragment.requireView().findViewById<View>(R.id.restoreDeleteBar).visibility)
        row(0).performClick()
        layOut()
        assertTrue(viewModel.selectedIds.isEmpty())
        assertEquals(activity.getString(R.string.trash_title), activity.title.toString())
        assertEquals(View.GONE, fragment.requireView().findViewById<View>(R.id.restoreDeleteBar).visibility)
    }

    @Test
    fun deletingTheSelectionAsksFirstAndDeletesExactlyItsFiles() {
        val kept = trash("kept.txt", 1_000)
        val selected = trash("gone.txt", 2_000)
        launch(2)
        row(0).performClick()
        fragment.requireView().findViewById<View>(R.id.deletePermanentlyButton).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        // Both the file and its info file go, nothing of the other entry.
        assertEquals(listOf(selected.file.path, selected.infoFile.path), viewModel.pendingDeletePaths)
        val dialog = latestAlertDialog()
        assertEquals(
            activity.resources.getQuantityString(R.plurals.trash_delete_message_format, 1, 1),
            dialog.findViewById<TextView>(android.R.id.message)!!.text.toString()
        )
        assertNull(startedService())
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(FileJobService::class.java.name, startedService()?.component?.className)
        assertTrue(viewModel.pendingDeletePaths.isEmpty())
        assertTrue(viewModel.selectedIds.isEmpty())
        // Nothing was deleted by the screen itself; the job does that.
        assertTrue(kept.file.exists() && selected.file.exists())
    }

    @Test
    fun cancellingTheQuestionDeletesNothing() {
        trash("a.txt", 1_000)
        launch(1)
        row(0).performClick()
        fragment.requireView().findViewById<View>(R.id.deletePermanentlyButton).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        latestAlertDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(startedService())
        assertEquals(1, viewModel.selectedIds.size)
    }

    @Test
    fun confirmationAfterProcessDeathDeletesNothing() {
        trash("a.txt", 1_000)
        launch(1)
        // The view model was recreated empty while the dialog stayed open.
        viewModel.pendingDeletePaths = emptyList()
        fragment.deleteTrashEntries()
        assertNull(startedService())
    }

    @Test(timeout = 60_000)
    fun deleteQuestionRestoredAfterProcessDeathIsClosed() {
        trash("a.txt", 1_000)
        launch(1)
        row(0).performClick()
        fragment.requireView().findViewById<View>(R.id.deletePermanentlyButton).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val state = Bundle()
        controller.pause().stop().saveInstanceState(state).destroy()
        // A new process: the screen comes back from its saved state, with a new, empty view model.
        controller = Robolectric.buildActivity(TrashActivity::class.java).setup(state)
        idleMainUntil { viewModel.isLoading.value == false && viewModel.items.value?.size == 1 }
        assertTrue(fragment.childFragmentManager.fragments.none { it is ConfirmDeleteTrashEntriesDialogFragment })
    }

    @Test
    fun rotatingKeepsTheDeleteQuestion() {
        trash("a.txt", 1_000)
        launch(1)
        row(0).performClick()
        fragment.requireView().findViewById<View>(R.id.deletePermanentlyButton).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        controller.recreate()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(fragment.childFragmentManager.fragments.any { it is ConfirmDeleteTrashEntriesDialogFragment })
        assertEquals(2, viewModel.pendingDeletePaths.size)
    }

    @Test
    fun emptyTrashAsksAboutAllEntries() {
        val entries = listOf(trash("a.txt", 1_000), trash("b.txt", 2_000), trash("c", 3_000, isDirectory = true))
        launch(3)
        @Suppress("DEPRECATION")
        fragment.onOptionsItemSelected(RoboMenuItem(R.id.action_empty))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(
            entries.flatMap { listOf(it.file.path, it.infoFile.path) }.toSet(), viewModel.pendingDeletePaths.toSet()
        )
        assertEquals(
            activity.resources.getQuantityString(R.plurals.trash_empty_message_format, 3, 3),
            latestAlertDialog().findViewById<TextView>(android.R.id.message)!!.text.toString()
        )
    }

    @Test
    fun selectAllThenRestoreHandsEveryEntryToTheJob() {
        trash("a.txt", 1_000)
        trash("b.txt", 2_000)
        launch(2)
        @Suppress("DEPRECATION")
        fragment.onOptionsItemSelected(RoboMenuItem(R.id.action_select_all))
        assertEquals(viewModel.items.value!!.map { it.entry.id }.toSet(), viewModel.selectedIds)
        assertEquals(activity.getString(R.string.trash_selected_format, 2), activity.title.toString())
        fragment.requireView().findViewById<View>(R.id.restoreButton).performClick()
        assertEquals(FileJobService::class.java.name, startedService()?.component?.className)
        assertTrue(viewModel.selectedIds.isEmpty())
    }

    @Test
    fun reloadDropsSelectionOfEntriesThatAreGone() {
        val gone = trash("a.txt", 1_000)
        trash("b.txt", 2_000)
        launch(2)
        @Suppress("DEPRECATION")
        fragment.onOptionsItemSelected(RoboMenuItem(R.id.action_select_all))
        gone.file.delete()
        viewModel.reload()
        idleMainUntil { viewModel.isLoading.value == false && viewModel.items.value?.size == 1 }
        assertEquals(setOf(viewModel.items.value!!.single().entry.id), viewModel.selectedIds)
    }

    @Test
    fun upNavigationClosesTheScreen() {
        launch(0)
        @Suppress("DEPRECATION")
        assertTrue(fragment.onOptionsItemSelected(RoboMenuItem(android.R.id.home)))
        assertTrue(activity.isFinishing)
    }
}
