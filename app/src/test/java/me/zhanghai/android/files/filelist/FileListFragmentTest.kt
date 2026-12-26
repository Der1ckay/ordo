/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import android.Manifest
import android.app.Activity
import android.app.AppOpsManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.widget.SearchView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.net.URI
import java.time.Duration
import java8.nio.file.Path
import java8.nio.file.Paths
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.fileProviderUri
import me.zhanghai.android.files.filejob.FileJobService
import me.zhanghai.android.files.filejob.NioTestFileSystem
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.idleMainUntil
import me.zhanghai.android.files.theme.night.NightModeHelper
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.Failure
import me.zhanghai.android.files.util.Success
import me.zhanghai.android.files.util.extraPath
import me.zhanghai.android.files.util.extraPathList
import me.zhanghai.android.files.viewer.text.TextEditorActivity
import me.zhanghai.android.files.viewer.text.TextEditorInternalActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.fakes.RoboMenuItem
import org.robolectric.shadows.ShadowEnvironment
import org.robolectric.shadows.ShadowToast

/**
 * The file list on real folders: FileListActivity hosts the fragment, the folders live in a temporary directory and
 * are read through [NioTestFileSystem] (the Linux provider needs Android's native syscalls, which the JVM lacks).
 */
@RunWith(RobolectricTestRunner::class)
class FileListFragmentTest {
    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var rootDir: File
    private lateinit var controller: ActivityController<FileListActivity>

    private val activity: FileListActivity
        get() = controller.get()

    private val fragment: FileListFragment
        get() = activity.supportFragmentManager.findFragmentById(android.R.id.content) as FileListFragment

    private val viewModel: FileListViewModel
        get() = ViewModelProvider(fragment)[FileListViewModel::class.java]

    private val list: RecyclerView
        get() = fragment.requireView().findViewById(R.id.recyclerView)

    private val adapter: FileListAdapter
        get() = list.adapter as FileListAdapter

    private val toolbar: Toolbar
        get() = fragment.requireView().findViewById(R.id.toolbar)

    private val overlayToolbar: Toolbar
        get() = fragment.requireView().findViewById(R.id.overlayToolbar)

    private val bottomToolbar: Toolbar
        get() = fragment.requireView().findViewById(R.id.bottomToolbar)

    private val selectionBar: View
        get() = fragment.requireView().findViewById(R.id.selectionBar)

    @Before
    fun setUp() {
        useRobolectricApplication()
        // As the app does at start: without it NightModeHelper keeps every activity of every test (3 MB each).
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
        if (FileSystemProvider.installedProviders().none { it.scheme == SCHEME }) {
            FileSystemProvider.installProvider(NioTestFileSystem().provider())
        }
        // No rationale dialog for storage or notifications in front of the list.
        val application = RuntimeEnvironment.getApplication()
        shadowOf(application.getSystemService(AppOpsManager::class.java)).setMode(
            "android:manage_external_storage", application.applicationInfo.uid, application.packageName,
            AppOpsManager.MODE_ALLOWED
        )
        // Environment.isExternalStorageManager() asks about the first external folder, Robolectric has none.
        ShadowEnvironment.addExternalDir("emulated")
        shadowOf(application).grantPermissions(
            Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.POST_NOTIFICATIONS
        )
        Settings.FILE_LIST_SORT_OPTIONS.putValue(
            FileSortOptions(FileSortOptions.By.NAME, FileSortOptions.Order.ASCENDING, true)
        )
        Settings.FILE_LIST_VIEW_TYPE.putValue(FileViewType.LIST)
        Settings.FILE_LIST_SHOW_HIDDEN_FILES.putValue(false)
        Settings.FILE_LIST_SEARCH_REGEX.putValue(false)
        Settings.FILE_LIST_SEARCH_CONTENT.putValue(false)
        rootDir = temp.newFolder("root")
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) {
            // The paste state is shared by all lists of the process.
            runCatching { viewModel.clearPasteState() }
            controller.pause().stop().destroy()
            // The fades wait for their end in GlobalScope; unfinished they would hold the activity after the test.
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        }
    }

    /** Runs the jobs the list handed to FileJobService (Robolectric does not start services), so none is left over. */
    private fun runStartedJobs() {
        val service = Robolectric.buildService(FileJobService::class.java).create()
        idleMainUntil { FileJobService.runningJobCount == 0 }
        service.destroy()
    }

    private fun nio(file: File): Path = Paths.get(URI.create("$SCHEME://${file.absolutePath}"))

    private fun file(name: String, bytes: Int = 1, dir: File = rootDir): File =
        File(dir, name).apply { writeBytes(ByteArray(bytes) { 'x'.code.toByte() }) }

    private fun folder(name: String, dir: File = rootDir): File = File(dir, name).apply { mkdirs() }

    private fun launch(intent: Intent = FileListActivity.createViewIntent(nio(rootDir)), expectSuccess: Boolean = true) {
        controller = Robolectric.buildActivity(FileListActivity::class.java, intent).setup()
        if (expectSuccess) {
            awaitList(nio(rootDir).takeIf { intent.extraPath == it })
        }
    }

    /** Waits until the list of [path] (or of whatever folder is current) is loaded and lays the rows out. */
    private fun awaitList(path: Path? = null) {
        idleMainUntil {
            (path == null || viewModel.currentPath == path) && viewModel.fileListStateful is Success
        }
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

    /** Runs the fades and slides to their end. */
    private fun settle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        layOut()
    }

    private fun names(): List<String> = (0 until adapter.itemCount).map { adapter.getItem(it).name }

    private fun position(name: String): Int = names().indexOf(name).also { assertTrue("$name in ${names()}", it >= 0) }

    private fun row(name: String): View = list.findViewHolderForAdapterPosition(position(name))!!.itemView

    private fun item(name: String): FileItem = adapter.getItem(position(name))

    private fun selectedNames(): Set<String> = viewModel.selectedFiles.map { it.name }.toSet()

    private fun subtitle(): String = toolbar.subtitle.toString()

    private fun clickSelectionBar(buttonId: Int) {
        assertTrue(selectionBar.isVisible)
        assertTrue(selectionBar.findViewById<View>(buttonId).performClick())
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun selectionMoreAction(itemId: Int) {
        val field = FileListFragment::class.java.getDeclaredField("selectionMoreMenu").apply {
            isAccessible = true
        }
        val menu = field.get(fragment) as androidx.appcompat.view.menu.MenuBuilder
        assertTrue("Selection More menu contains action $itemId", menu.findItem(itemId) != null)
        assertTrue(menu.performIdentifierAction(itemId, 0))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun overlayAction(itemId: Int) {
        assertTrue(overlayToolbar.menu.performIdentifierAction(itemId, 0))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun bottomAction(itemId: Int) {
        assertTrue(bottomToolbar.menu.performIdentifierAction(itemId, 0))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun option(itemId: Int) {
        assertTrue(fragment.onOptionsItemSelected(RoboMenuItem(itemId)))
        shadowOf(Looper.getMainLooper()).idle()
        layOut()
    }

    private fun back() {
        activity.onBackPressedDispatcher.onBackPressed()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun childDialogs() = fragment.childFragmentManager.fragments.filterIsInstance<androidx.fragment.app.DialogFragment>()

    private fun startedActivity(): Intent = shadowOf(activity).nextStartedActivity!!

    @Suppress("DEPRECATION")
    private fun Intent.target(): Intent = getParcelableExtra(Intent.EXTRA_INTENT)!!

    private fun string(id: Int, vararg args: Any): String = activity.getString(id, *args)

    private fun quantity(id: Int, count: Int): String = activity.resources.getQuantityString(id, count, count)

    // Listing

    @Test
    fun listsTheFolderWithFoldersFirstAndCountsThemInTheSubtitle() {
        file("b.txt")
        file("a.txt")
        folder("Docs")
        launch()

        assertEquals(listOf("Docs", "a.txt", "b.txt"), names())
        assertEquals(
            quantity(R.plurals.file_list_subtitle_directory_count_format, 1) +
                string(R.string.file_list_subtitle_separator) +
                quantity(R.plurals.file_list_subtitle_file_count_format, 2),
            subtitle()
        )
        assertEquals(string(R.string.file_list_title), activity.title.toString())
        assertEquals("a.txt", row("a.txt").findViewById<TextView>(R.id.nameText).text.toString())
        assertFalse(fragment.requireView().findViewById<View>(R.id.emptyView).isVisible)
        assertFalse(selectionBar.isVisible)
    }

    @Test
    fun anEmptyFolderShowsTheEmptyView() {
        launch()

        assertEquals(0, adapter.itemCount)
        assertTrue(fragment.requireView().findViewById<View>(R.id.emptyView).isVisible)
        assertFalse(fragment.requireView().findViewById<View>(R.id.errorText).isVisible)
        assertEquals(string(R.string.empty), subtitle())
    }

    @Test
    fun aMissingFolderShowsTheErrorInsteadOfAList() {
        val missing = File(rootDir, "gone")
        launch(FileListActivity.createViewIntent(nio(missing)), expectSuccess = false)
        idleMainUntil { viewModel.fileListStateful is Failure }
        shadowOf(Looper.getMainLooper()).idle()

        val errorText = fragment.requireView().findViewById<TextView>(R.id.errorText)
        assertTrue(errorText.isVisible)
        assertTrue(errorText.text.toString(), errorText.text.contains("NoSuchFileException"))
        assertEquals(string(R.string.error), subtitle())
        assertFalse(fragment.requireView().findViewById<View>(R.id.emptyView).isVisible)
        assertEquals(nio(missing), viewModel.currentPath)
    }

    @Test
    fun anUnreadableFolderShowsAccessDenied() {
        val locked = folder("locked")
        file("inside.txt", dir = locked)
        assumeFalse("root reads every folder", System.getProperty("user.name") == "root")
        assertTrue(locked.setReadable(false, false) && locked.setExecutable(false, false))
        try {
            launch(FileListActivity.createViewIntent(nio(locked)), expectSuccess = false)
            idleMainUntil { viewModel.fileListStateful is Failure }
            shadowOf(Looper.getMainLooper()).idle()

            val errorText = fragment.requireView().findViewById<TextView>(R.id.errorText)
            assertTrue(errorText.isVisible)
            assertTrue(errorText.text.toString(), errorText.text.contains("AccessDeniedException"))
        } finally {
            locked.setReadable(true, false)
            locked.setExecutable(true, false)
        }
    }

    @Test
    fun hiddenFilesShowOnlyWhenAskedFor() {
        file(".secret")
        file("plain.txt")
        launch()
        assertEquals(listOf("plain.txt"), names())

        option(R.id.action_show_hidden_files)

        assertTrue(Settings.FILE_LIST_SHOW_HIDDEN_FILES.value!!)
        // Sorting by name skips the leading dot: "secret" comes after "plain".
        assertEquals(listOf("plain.txt", ".secret"), names())
        activity.invalidateOptionsMenu()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(toolbar.menu.findItem(R.id.action_show_hidden_files).isChecked)
    }

    @Test
    fun showInFolderOpensTheParentWithTheFileSelected() {
        file("a.txt")
        file("b.txt")
        launch(FileListActivity.createShowInFolderIntent(nio(File(rootDir, "b.txt"))))

        assertEquals(nio(rootDir), viewModel.currentPath)
        assertEquals(setOf("b.txt"), selectedNames())
        assertTrue(selectionBar.isVisible)
    }

    @Test
    fun copyPathPutsTheFolderOnTheClipboard() {
        launch()

        option(R.id.action_copy_path)

        val clipboard = activity.getSystemService(android.content.ClipboardManager::class.java)
        assertEquals(nio(rootDir).toUserFriendlyString(), clipboard.primaryClip!!.getItemAt(0).text.toString())
    }

    @Test
    fun addBookmarkConfirmsWithAToast() {
        launch()

        option(R.id.action_add_bookmark)

        assertEquals(string(R.string.file_add_bookmark_success), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun navigateToAsksForAPath() {
        launch()

        option(R.id.action_navigate_to)

        assertEquals(listOf(NavigateToPathDialogFragment::class.java), childDialogs().map { it.javaClass })
    }

    @Test
    fun newTaskOpensTheFolderInAnotherWindow() {
        launch()

        option(R.id.action_new_task)

        val intent = startedActivity()
        assertEquals(FileListActivity::class.java.name, intent.component!!.className)
        assertEquals(nio(rootDir), intent.extraPath)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_DOCUMENT != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_MULTIPLE_TASK != 0)
    }

    @Test
    fun refreshShowsAFileAddedMeanwhile() {
        launch()
        assertEquals(0, adapter.itemCount)
        file("late.txt")

        option(R.id.action_refresh)
        idleMainUntil { viewModel.fileListStateful.let { it is Success && it.value.isNotEmpty() } }
        layOut()

        assertEquals(listOf("late.txt"), names())
    }

    @Test
    fun copyToAsksForAFolderAndCopiesThere() {
        file("a.txt")
        val docs = folder("Docs")
        launch()
        assertTrue(row("a.txt").performLongClick())
        shadowOf(Looper.getMainLooper()).idle()

        overlayAction(R.id.action_copy_to)

        assertTrue(selectedNames().isEmpty())
        val request = shadowOf(activity).nextStartedActivityForResult!!
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, request.intent.action)
        assertEquals(nio(rootDir), request.intent.extraPath)
        shadowOf(activity).receiveResult(
            request.intent, Activity.RESULT_OK, Intent().apply { extraPath = nio(docs) }
        )
        shadowOf(Looper.getMainLooper()).idle()

        val service = shadowOf(activity.application).nextStartedService
        assertEquals(FileJobService::class.java.name, service?.component?.className)
        runStartedJobs()
        assertEquals("x", File(docs, "a.txt").readText())
        assertTrue(File(rootDir, "a.txt").exists())
    }

    @Test
    fun aCancelledFolderPickCopiesNothing() {
        file("a.txt")
        launch()
        assertTrue(row("a.txt").performLongClick())
        shadowOf(Looper.getMainLooper()).idle()
        overlayAction(R.id.action_move_to)

        val request = shadowOf(activity).nextStartedActivityForResult!!
        shadowOf(activity).receiveResult(request.intent, Activity.RESULT_CANCELED, null)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(null, shadowOf(activity.application).nextStartedService)
    }

    // Navigation

    @Test
    fun openingASubfolderAndGoingBackReturnsToTheStartFolderThenLeaves() {
        val docs = folder("Docs")
        file("inner.txt", dir = docs)
        file("a.txt")
        launch()

        assertTrue(row("Docs").performClick())
        awaitList(nio(docs))
        assertEquals(listOf("inner.txt"), names())

        back()
        awaitList(nio(rootDir))
        assertEquals(listOf("Docs", "a.txt"), names())
        assertFalse(activity.isFinishing)

        // The folder Ordo opened the list on is where back stops walking up.
        back()
        assertTrue(activity.isFinishing)
    }

    @Test
    fun navigateUpFromTheMenuWalksToTheParent() {
        val docs = folder("Docs")
        launch(FileListActivity.createViewIntent(nio(docs)))
        awaitList(nio(docs))

        option(R.id.action_navigate_up)

        awaitList(nio(rootDir))
        assertEquals(listOf("Docs"), names())
    }

    // Selection

    @Test
    fun longPressSelectsAndTheSelectionBarTakesTheMainActions() {
        file("a.txt")
        file("b.txt")
        launch()

        assertTrue(row("a.txt").performLongClick())
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(setOf("a.txt"), selectedNames())
        assertTrue(selectionBar.isVisible)
        assertFalse(fragment.requireView().findViewById<View>(R.id.speedDialView).isVisible)
        assertEquals(string(R.string.file_list_select_title_format, 1), overlayToolbar.title.toString())
        for (id in listOf(
            R.id.selectionMoveButton, R.id.selectionCopyButton, R.id.selectionMoreButton
        )) {
            assertTrue(selectionBar.findViewById<View>(id).isVisible)
        }
        assertTrue(selectionBar.findViewById<View>(R.id.selectionMoreButton).isClickable)
        // The bar's actions are not repeated in the toolbar.
        assertFalse(overlayToolbar.menu.findItem(R.id.action_delete).isVisible)
        assertFalse(overlayToolbar.menu.findItem(R.id.action_rename).isVisible)

        // While something is selected a tap selects too, it does not open.
        layOut()
        assertTrue(row("b.txt").performClick())
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(setOf("a.txt", "b.txt"), selectedNames())
        assertEquals(string(R.string.file_list_select_title_format, 2), overlayToolbar.title.toString())
        assertNullStarted()

        // A second tap deselects.
        layOut()
        assertTrue(row("b.txt").performClick())
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(setOf("a.txt"), selectedNames())
    }

    private fun assertNullStarted() {
        assertEquals(null, shadowOf(activity).nextStartedActivity)
    }

    @Test
    fun selectAllAndBackClearsTheSelectionBeforeLeaving() {
        file("a.txt")
        file("b.txt")
        folder("Docs")
        launch()

        option(R.id.action_select_all)
        assertEquals(setOf("Docs", "a.txt", "b.txt"), selectedNames())

        back()
        settle()

        assertTrue(selectedNames().isEmpty())
        assertFalse(selectionBar.isVisible)
        assertFalse(activity.isFinishing)
        assertEquals(nio(rootDir), viewModel.currentPath)
    }

    @Test
    fun selectAllInTheSelectionMenuSelectsEveryFile() {
        file("a.txt")
        file("b.txt")
        launch()
        assertTrue(row("a.txt").performLongClick())
        shadowOf(Looper.getMainLooper()).idle()

        overlayAction(R.id.action_select_all)

        assertEquals(setOf("a.txt", "b.txt"), selectedNames())
    }

    @Test
    fun unselectAllKeepsSelectionToolbarOpenAndCanSelectAgain() {
        file("a.txt")
        file("b.txt")
        launch()
        assertTrue(row("a.txt").performLongClick())
        shadowOf(Looper.getMainLooper()).idle()

        overlayAction(R.id.action_select_all)
        assertEquals(setOf("a.txt", "b.txt"), selectedNames())
        assertEquals(string(R.string.unselect_all), overlayToolbar.menu.findItem(R.id.action_select_all).title)

        overlayAction(R.id.action_select_all)
        assertTrue(selectedNames().isEmpty())
        assertTrue(selectionBar.isVisible)
        assertTrue(overlayToolbar.isVisible)
        assertEquals(string(R.string.select_all), overlayToolbar.menu.findItem(R.id.action_select_all).title)

        // The menu stays active, so tapping a file selects it instead of opening it.
        assertTrue(row("a.txt").performClick())
        assertEquals(setOf("a.txt"), selectedNames())

        overlayAction(R.id.action_select_all)
        assertEquals(setOf("a.txt", "b.txt"), selectedNames())
        assertTrue(selectionBar.isVisible)
    }


    // Selection bar actions

    @Test
    fun copyThenPasteInASubfolderStartsTheCopyJob() {
        file("a.txt")
        val docs = folder("Docs")
        launch()
        assertTrue(row("a.txt").performLongClick())
        shadowOf(Looper.getMainLooper()).idle()

        clickSelectionBar(R.id.selectionCopyButton)

        assertTrue(selectedNames().isEmpty())
        assertTrue(viewModel.pasteState.copy)
        assertEquals(listOf(nio(File(rootDir, "a.txt"))), viewModel.pasteState.files.map { it.path })
        assertEquals(string(R.string.file_list_paste_copy_title_format, 1), bottomToolbar.title.toString())
        assertEquals(
            string(R.string.file_list_paste_action_copy_here),
            bottomToolbar.menu.findItem(R.id.action_paste).title.toString()
        )

        layOut()
        assertTrue(row("Docs").performClick())
        awaitList(nio(docs))
        bottomAction(R.id.action_paste)

        val service = shadowOf(activity.application).nextStartedService
        assertEquals(FileJobService::class.java.name, service?.component?.className)
        assertTrue(viewModel.pasteState.files.isEmpty())
        runStartedJobs()
        assertEquals("x", File(docs, "a.txt").readText())
        assertTrue(File(rootDir, "a.txt").exists())
    }

    @Test
    fun moveActionQueuesSelectedFilesForTheDestinationPicker() {
        file("a.txt")
        file("b.txt")
        launch()
        option(R.id.action_select_all)

        clickSelectionBar(R.id.selectionMoveButton)

        val pending = FileListFragment::class.java.getDeclaredField("pendingTransfer")
            .apply { isAccessible = true }.get(fragment) as Pair<*, *>
        assertEquals(false, pending.first)
        assertEquals(setOf("a.txt", "b.txt"), (pending.second as List<*>).map { it.toString().substringAfterLast('/') }.toSet())
        assertTrue(viewModel.selectedFiles.isEmpty())
        assertTrue(viewModel.pasteState.files.isEmpty())
    }

    @Test
    fun deleteAsksBeforeAnythingIsDeleted() {
        file("a.txt")
        launch()
        assertTrue(row("a.txt").performLongClick())
        shadowOf(Looper.getMainLooper()).idle()

        selectionMoreAction(R.id.action_delete)

        assertEquals(listOf(ConfirmDeleteFilesDialogFragment::class.java), childDialogs().map { it.javaClass })
        assertEquals(null, shadowOf(activity.application).nextStartedService)
        assertTrue(File(rootDir, "a.txt").exists())
    }

    @Test
    fun renameOfOneFileShowsTheRenameDialogAndEndsTheSelection() {
        file("a.txt")
        launch()
        assertTrue(row("a.txt").performLongClick())
        shadowOf(Looper.getMainLooper()).idle()

        overlayAction(R.id.action_rename)

        assertEquals(listOf(RenameFileDialogFragment::class.java), childDialogs().map { it.javaClass })
        assertTrue(selectedNames().isEmpty())
    }

    @Test
    fun renameOfSeveralFilesShowsTheBatchRename() {
        file("a.txt")
        file("b.txt")
        launch()
        option(R.id.action_select_all)

        overlayAction(R.id.action_rename)

        assertEquals(listOf(BatchRenameDialogFragment::class.java), childDialogs().map { it.javaClass })
    }

    @Test
    fun shareSendsTheContentUrisOfTheSelectedFiles() {
        file("a.txt")
        file("b.txt")
        launch()
        option(R.id.action_select_all)

        selectionMoreAction(R.id.action_share)

        val chooser = startedActivity()
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val send = chooser.target()
        assertEquals(Intent.ACTION_SEND_MULTIPLE, send.action)
        @Suppress("DEPRECATION")
        val streams = send.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals(
            setOf(nio(File(rootDir, "a.txt")).fileProviderUri, nio(File(rootDir, "b.txt")).fileProviderUri),
            streams.toSet()
        )
        assertTrue(selectedNames().isEmpty())
    }

    @Test
    fun openWithOffersOrdosEditorAndOpenAsForATextFile() {
        file("notes.txt")
        launch()

        fragment.openFileWith(item("notes.txt"))

        val chooser = startedActivity()
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val initial = chooser.getParcelableArrayExtra(Intent.EXTRA_INITIAL_INTENTS)!!.map { it as Intent }
        // The system chooser shows two extra entries at most.
        assertEquals(2, initial.size)
        assertEquals(TextEditorInternalActivity::class.java.name, initial[0].component!!.className)
        assertEquals(OpenFileAsDialogActivity::class.java.name, initial[1].component!!.className)
        @Suppress("DEPRECATION")
        val excluded = chooser.getParcelableArrayExtra(Intent.EXTRA_EXCLUDE_COMPONENTS)!!
            .map { (it as android.content.ComponentName).className }
        assertEquals(listOf(TextEditorActivity::class.java.name), excluded)
        assertEquals(Intent.ACTION_VIEW, chooser.target().action)
        assertEquals(nio(File(rootDir, "notes.txt")).fileProviderUri, chooser.target().data)
    }

    @Test
    fun openWithKeepsEditForOtherFiles() {
        file("data.bin")
        launch()

        fragment.openFileWith(item("data.bin"))

        val initial = startedActivity().getParcelableArrayExtra(Intent.EXTRA_INITIAL_INTENTS)!!.map { it as Intent }
        assertEquals(2, initial.size)
        assertEquals(EditFileActivity::class.java.name, initial[0].component!!.className)
        assertEquals(OpenFileAsDialogActivity::class.java.name, initial[1].component!!.className)
    }

    @Test
    fun tappingATextFileOpensItInOrdosEditor() {
        file("notes.txt")
        launch()

        assertTrue(row("notes.txt").performClick())

        val intent = startedActivity()
        assertEquals(TextEditorInternalActivity::class.java.name, intent.component!!.className)
        assertEquals(nio(File(rootDir, "notes.txt")).fileProviderUri, intent.data)
        assertEquals(nio(File(rootDir, "notes.txt")), intent.extraPath)
    }

    @Test
    fun shareOfTheCurrentFolderFromTheMenu() {
        launch()

        option(R.id.action_share)

        val send = startedActivity().target()
        assertEquals(Intent.ACTION_SEND, send.action)
    }

    // Sort and view

    @Test
    fun sortBySizeThenDescending() {
        file("a.txt", 3)
        file("b.txt", 100)
        file("c.txt", 10)
        launch()
        assertEquals(listOf("a.txt", "b.txt", "c.txt"), names())

        option(R.id.action_sort_by_size)
        assertEquals(FileSortOptions.By.SIZE, viewModel.sortOptions.by)
        assertEquals(listOf("a.txt", "c.txt", "b.txt"), names())

        // The menu shows ascending as checked, so the item switches to descending.
        activity.invalidateOptionsMenu()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(toolbar.menu.findItem(R.id.action_sort_by_size).isChecked)
        assertTrue(toolbar.menu.findItem(R.id.action_sort_order_ascending).isChecked)
        option(R.id.action_sort_order_ascending)

        assertEquals(FileSortOptions.Order.DESCENDING, viewModel.sortOptions.order)
        assertEquals(listOf("b.txt", "c.txt", "a.txt"), names())
    }

    @Test
    fun directoriesFirstCanBeTurnedOff() {
        file("a.txt")
        folder("b")
        launch()
        assertEquals(listOf("b", "a.txt"), names())
        activity.invalidateOptionsMenu()
        shadowOf(Looper.getMainLooper()).idle()

        option(R.id.action_sort_directories_first)

        assertFalse(viewModel.sortOptions.isDirectoriesFirst)
        assertEquals(listOf("a.txt", "b"), names())
    }

    @Test
    fun gridViewUsesSeveralColumnsAndListOne() {
        file("a.txt")
        launch()
        val layoutManager = list.layoutManager as GridLayoutManager
        assertEquals(1, layoutManager.spanCount)

        option(R.id.action_view_grid)
        assertTrue(viewModel.viewType.isGrid)
        assertTrue(layoutManager.spanCount >= 2)

        option(R.id.action_size_large)
        assertEquals(FileViewType.GRID_LARGE, viewModel.viewType)

        option(R.id.action_view_list)
        assertEquals(FileViewType.LIST_LARGE, viewModel.viewType)
        assertEquals(1, layoutManager.spanCount)
    }

    // Search

    @Test
    fun searchFindsFilesInSubfoldersAndClosingItShowsTheFolderAgain() {
        Settings.FILE_LIST_SEARCH_REGEX.putValue(true)
        val docs = folder("Docs")
        file("note1.txt")
        file("note2.txt", dir = docs)
        file("other.txt")
        launch()
        activity.invalidateOptionsMenu()
        shadowOf(Looper.getMainLooper()).idle()

        val searchItem = toolbar.menu.findItem(R.id.action_search)
        assertTrue(searchItem.expandActionView())
        val searchView = searchItem.actionView as SearchView
        searchView.isIconified = false
        viewModel.isSearchViewExpanded = true
        shadowOf(Looper.getMainLooper()).idle()
        searchView.setQuery("^note", true)
        idleMainUntil { viewModel.searchState.isSearching && viewModel.fileListStateful is Success }
        layOut()

        assertEquals(setOf("note1.txt", "note2.txt"), names().toSet())
        // The view and sort options make no sense for results; the search options do.
        assertFalse(toolbar.menu.findItem(R.id.action_view_sort).isVisible)
        assertTrue(toolbar.menu.findItem(R.id.action_search_regex).isVisible)

        assertTrue(searchItem.collapseActionView())
        awaitList(nio(rootDir))
        assertFalse(viewModel.searchState.isSearching)
        assertEquals(listOf("Docs", "note1.txt", "other.txt"), names())
    }

    // Rotation and process death

    @Test
    fun rotationKeepsTheFolderAndTheSelection() {
        val docs = folder("Docs")
        file("inner.txt", dir = docs)
        launch()
        assertTrue(row("Docs").performClick())
        awaitList(nio(docs))
        assertTrue(row("inner.txt").performLongClick())
        shadowOf(Looper.getMainLooper()).idle()

        controller.recreate()
        awaitList(nio(docs))

        assertEquals(nio(docs), viewModel.currentPath)
        assertEquals(setOf("inner.txt"), selectedNames())
        assertTrue(selectionBar.isVisible)
        assertEquals(string(R.string.file_list_select_title_format, 1), overlayToolbar.title.toString())
    }

    @Test
    fun afterProcessDeathTheListComesBackToTheFolderTheUserWasIn() {
        val docs = folder("Docs")
        file("inner.txt", dir = docs)
        val intent = FileListActivity.createViewIntent(nio(rootDir))
        launch(intent)
        assertTrue(row("Docs").performClick())
        awaitList(nio(docs))
        val state = Bundle()
        controller.saveInstanceState(state)
        controller.pause().stop().destroy()

        controller = Robolectric.buildActivity(FileListActivity::class.java, intent).setup(state)
        awaitList(nio(docs))

        assertEquals(listOf("inner.txt"), names())
    }

    // A start folder that another app names

    @Test
    fun aForeignStartOnANonLocalFolderFallsBackToTheDefaultFolder() {
        // No stamp: the intent looks like another app's.
        val intent = Intent(Intent.ACTION_VIEW).setClass(RuntimeEnvironment.getApplication(), FileListActivity::class.java)
            .apply { extraPath = nio(rootDir) }
        launch(intent, expectSuccess = false)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(Settings.FILE_LIST_DEFAULT_DIRECTORY.value, viewModel.currentPath)
    }

    // Pick modes

    private fun pickIntent(action: String, type: String = "*/*"): Intent =
        FileListActivity.own(Intent(RuntimeEnvironment.getApplication(), FileListActivity::class.java))
            .setAction(action)
            .setType(type)
            .apply { extraPath = nio(rootDir) }

    @Test
    fun openDocumentPicksTheTappedFileWithWriteAccess() {
        file("a.txt")
        folder("Docs")
        launch(pickIntent(Intent.ACTION_OPEN_DOCUMENT))

        assertEquals(quantity(R.plurals.file_list_title_open_file, 1), activity.title.toString())
        // Folders cannot be picked, a long press on one selects nothing.
        assertTrue(row("Docs").performLongClick())
        assertTrue(selectedNames().isEmpty())

        assertTrue(row("a.txt").performClick())

        val shadow = shadowOf(activity)
        assertTrue(activity.isFinishing)
        assertEquals(Activity.RESULT_OK, shadow.resultCode)
        val result = shadow.resultIntent
        val path = nio(File(rootDir, "a.txt"))
        assertEquals(path, result.extraPath)
        assertEquals(path.fileProviderUri, result.data)
        assertTrue(result.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue(result.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0)
    }

    @Test
    fun getContentPicksReadOnly() {
        file("a.txt")
        launch(pickIntent(Intent.ACTION_GET_CONTENT))

        assertTrue(row("a.txt").performClick())

        val result = shadowOf(activity).resultIntent
        assertTrue(result.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(0, result.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }

    @Test
    fun openingAFolderWhilePickingNavigatesIntoIt() {
        val docs = folder("Docs")
        file("inner.txt", dir = docs)
        launch(pickIntent(Intent.ACTION_GET_CONTENT))

        assertTrue(row("Docs").performClick())
        awaitList(nio(docs))

        assertFalse(activity.isFinishing)
        assertEquals(listOf("inner.txt"), names())
    }

    @Test
    fun onlyFilesOfTheAskedTypeCanBePicked() {
        file("a.txt")
        file("data.bin")
        launch(
            pickIntent(Intent.ACTION_OPEN_DOCUMENT)
                .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/plain"))
        )

        assertTrue(row("a.txt").isEnabled)
        assertFalse(row("data.bin").isEnabled)
    }

    @Test
    fun pickingSeveralFilesReturnsThemAllInClipData() {
        file("a.txt")
        file("b.txt")
        launch(pickIntent(Intent.ACTION_OPEN_DOCUMENT).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true))
        assertEquals(quantity(R.plurals.file_list_title_open_file, Int.MAX_VALUE), activity.title.toString())

        assertTrue(row("a.txt").performLongClick())
        shadowOf(Looper.getMainLooper()).idle()
        layOut()
        assertTrue(row("b.txt").performClick())
        shadowOf(Looper.getMainLooper()).idle()
        // The pick mode has no selection bar, its actions stay in the toolbar.
        assertFalse(selectionBar.isVisible)
        assertTrue(overlayToolbar.menu.findItem(R.id.action_open).isVisible)
        assertFalse(overlayToolbar.menu.findItem(R.id.action_create).isVisible)
        overlayAction(R.id.action_open)

        val result = shadowOf(activity).resultIntent
        assertEquals(2, result.clipData!!.itemCount)
        assertEquals(
            setOf(nio(File(rootDir, "a.txt")), nio(File(rootDir, "b.txt"))),
            result.extraPathList.toSet()
        )
    }

    @Test
    fun singlePickReplacesTheSelectionInsteadOfAddingToIt() {
        file("a.txt")
        file("b.txt")
        launch(pickIntent(Intent.ACTION_OPEN_DOCUMENT))

        assertTrue(row("a.txt").performLongClick())
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(overlayToolbar.menu.findItem(R.id.action_select_all).isVisible)
        assertEquals(setOf("a.txt"), selectedNames())
    }

    @Test
    fun openDocumentTreePicksTheCurrentFolderUnderASanitizedLabel() {
        folder("Docs")
        val label = "Extract\u0007 to " + "x".repeat(200)
        launch(pickIntent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(Intent.EXTRA_TITLE, label))
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(("Extract to " + "x".repeat(200)).take(120), subtitle())
        assertEquals(string(R.string.file_list_open_current_directory_format, "root"), bottomToolbar.title.toString())
        assertTrue(bottomToolbar.menu.findItem(R.id.action_open).isVisible)
        assertFalse(bottomToolbar.menu.findItem(R.id.action_create).isVisible)

        bottomAction(R.id.action_open)

        assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
        assertEquals(nio(rootDir), shadowOf(activity).resultIntent.extraPath)
    }

    @Test
    fun createDocumentSuggestsTheNameAndConfirmsAReplace() {
        file("a.txt")
        launch(pickIntent(Intent.ACTION_CREATE_DOCUMENT, "text/plain").putExtra(Intent.EXTRA_TITLE, "report.txt"))
        val nameEdit = fragment.requireView().findViewById<EditText>(R.id.bottomCreateFileNameEdit)

        assertEquals(string(R.string.file_list_title_create_file), activity.title.toString())
        assertTrue(nameEdit.isVisible)
        assertEquals("report.txt", nameEdit.text.toString())
        // The base name is selected, ready to be typed over.
        assertEquals(0, nameEdit.selectionStart)
        assertEquals("report".length, nameEdit.selectionEnd)

        nameEdit.setText("a.txt")
        bottomAction(R.id.action_create)
        assertEquals(listOf(ConfirmReplaceFileDialogFragment::class.java), childDialogs().map { it.javaClass })
        assertFalse(activity.isFinishing)
    }

    @Test
    fun createDocumentWithoutANameSaysSo() {
        launch(pickIntent(Intent.ACTION_CREATE_DOCUMENT, "text/plain"))
        val nameEdit = fragment.requireView().findViewById<EditText>(R.id.bottomCreateFileNameEdit)
        // Without a title the name comes from the type.
        assertEquals("file.txt", nameEdit.text.toString())

        nameEdit.setText("")
        bottomAction(R.id.action_create)

        assertEquals(string(R.string.file_list_create_file_name_error_empty), ShadowToast.getTextOfLatestToast())
        assertFalse(activity.isFinishing)
    }

    @Test
    fun createDocumentOfANewNameReturnsItsPath() {
        launch(pickIntent(Intent.ACTION_CREATE_DOCUMENT, "text/plain").putExtra(Intent.EXTRA_TITLE, "report.txt"))

        bottomAction(R.id.action_create)

        assertTrue(activity.isFinishing)
        assertEquals(nio(File(rootDir, "report.txt")), shadowOf(activity).resultIntent.extraPath)
        assertNotNull(shadowOf(activity).resultIntent.data)
    }

    companion object {
        private const val SCHEME = "nio-test"
    }
}
