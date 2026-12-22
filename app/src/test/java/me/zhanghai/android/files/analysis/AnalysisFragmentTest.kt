/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.analysis

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import java.io.File
import java.io.RandomAccessFile
import me.zhanghai.android.files.R
import me.zhanghai.android.files.filelist.OpenFileActivity
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.idleMainUntil
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.fakes.RoboMenuItem
import org.robolectric.shadows.ShadowDialog

/**
 * Storage analysis through [AnalysisActivity]: scanning a temp tree, overview results, cleanup pages,
 * cancel/rescan, and rotation keeping the done state.
 */
@RunWith(RobolectricTestRunner::class)
class AnalysisFragmentTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var controller: ActivityController<AnalysisActivity>
    private lateinit var root: File

    private val activity: AnalysisActivity
        get() = controller.get()

    private val fragment: AnalysisFragment
        get() = activity.supportFragmentManager.fragments.filterIsInstance<AnalysisFragment>().single()

    private val viewModel: AnalysisViewModel
        get() = ViewModelProvider(fragment)[AnalysisViewModel::class.java]

    private val overview: View
        get() = fragment.requireView().findViewById(R.id.overview)

    private val recycler: RecyclerView
        get() = fragment.requireView().findViewById(R.id.recyclerView)

    private val scanView: View
        get() = fragment.requireView().findViewById(R.id.scanView)

    @Before
    fun setUp() {
        useRobolectricApplication()
        Settings.MOTION.putValue("off")
        root = folder.newFolder("storage")
        seed(root)
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) {
            controller.pause().stop().destroy()
        }
    }

    private fun seed(dir: File) {
        val day = 24L * 60 * 60 * 1000
        val dup = ByteArray(2048) { 3 }
        File(dir, "Download").mkdirs()
        File(dir, "Download/a.bin").writeBytes(dup)
        File(dir, "Download/b.bin").writeBytes(dup)
        File(dir, "Download/app.apk").writeBytes(ByteArray(120))
        File(dir, "Download/stale.txt").also {
            it.writeText("stale")
            assertTrue(it.setLastModified(System.currentTimeMillis() - 200 * day))
        }
        RandomAccessFile(File(dir, "Download/big.bin"), "rw").use {
            it.setLength(StorageAnalysis.LARGE_FILE_SIZE)
        }
        File(dir, "DCIM").mkdirs()
        File(dir, "DCIM/photo.jpg").writeBytes(ByteArray(64))
        File(dir, "JunkEmpty").mkdirs()
    }

    private fun launch(page: String? = null, storage: File = root) {
        val intent = AnalysisActivity.createIntent(RuntimeEnvironment.getApplication(), storage.path, page)
        controller = Robolectric.buildActivity(AnalysisActivity::class.java, intent).setup()
        idleMainUntil {
            val state = viewModel.state.value
            state is AnalysisState.Done || state is AnalysisState.Failed
        }
        shadowOf(Looper.getMainLooper()).idle()
        layOut()
    }

    private fun layOut() {
        val content = fragment.requireView()
        content.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.EXACTLY)
        )
        content.layout(0, 0, 1080, 4000)
        if (recycler.isVisible) {
            recycler.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.EXACTLY)
            )
            recycler.layout(0, 0, 1080, 4000)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun toolbarTitle(): String =
        (activity.supportActionBar?.title ?: fragment.requireView().findViewById<Toolbar>(R.id.toolbar).title)
            .toString()

    private fun cardRows(listId: Int): List<MaterialCardView> {
        val list = fragment.requireView().findViewById<ViewGroup>(listId)
        return (0 until list.childCount).map { list.getChildAt(it) }.filterIsInstance<MaterialCardView>()
    }

    private fun cardNamed(listId: Int, label: String): MaterialCardView =
        cardRows(listId).single { it.contentDescription?.toString()?.contains(label) == true }

    private fun rowName(position: Int): String =
        recycler.findViewHolderForAdapterPosition(position)!!.itemView
            .findViewById<TextView>(R.id.nameText).text.toString()

    @Test
    fun activityHostsFragmentAndShowsOverviewAfterScan() {
        launch()
        assertTrue(viewModel.state.value is AnalysisState.Done)
        assertFalse(scanView.isVisible)
        assertTrue(overview.isVisible)
        assertFalse(recycler.isVisible)
        assertEquals(activity.getString(R.string.analysis_title), toolbarTitle())
        val done = (viewModel.state.value as AnalysisState.Done).result
        assertTrue(done.duplicates.isNotEmpty())
        assertTrue(done.large.isNotEmpty())
        assertTrue(done.apks.isNotEmpty())
        assertTrue(done.old.isNotEmpty())
    }

    @Test
    fun emptyStorageShowsOverviewWithoutCleanupRows() {
        val empty = folder.newFolder("blank")
        launch(storage = empty)
        assertTrue(overview.isVisible)
        assertTrue(cardRows(R.id.cleanupList).isEmpty())
        assertEquals(0, (viewModel.state.value as AnalysisState.Done).result.files.size)
    }

    @Test
    fun tappingCleanupOpensMatchingList() {
        launch()
        cardNamed(R.id.cleanupList, activity.getString(R.string.analysis_cleanup_duplicates)).performClick()
        layOut()
        assertEquals(listOf(AnalysisPage.Cleanup("duplicates")), viewModel.pages)
        assertTrue(recycler.isVisible)
        assertFalse(overview.isVisible)
        assertEquals(activity.getString(R.string.analysis_cleanup_duplicates), toolbarTitle())
        assertTrue(recycler.adapter!!.itemCount > 1)
        assertTrue((0 until recycler.adapter!!.itemCount).any { pos ->
            val holder = recycler.findViewHolderForAdapterPosition(pos) ?: return@any false
            holder.itemView.findViewById<TextView?>(R.id.nameText)?.text?.toString() in setOf("a.bin", "b.bin")
        })

        @Suppress("DEPRECATION")
        fragment.onOptionsItemSelected(RoboMenuItem(android.R.id.home))
        layOut()
        assertTrue(viewModel.pages.isEmpty())
        assertTrue(overview.isVisible)

        cardNamed(R.id.cleanupList, activity.getString(R.string.analysis_cleanup_large)).performClick()
        layOut()
        assertEquals(AnalysisPage.Cleanup("large"), viewModel.pages.single())
        assertEquals(activity.getString(R.string.analysis_cleanup_large), toolbarTitle())
        assertEquals("big.bin", rowName(0))

        @Suppress("DEPRECATION")
        fragment.onOptionsItemSelected(RoboMenuItem(android.R.id.home))
        cardNamed(R.id.cleanupList, activity.getString(R.string.analysis_cleanup_apks)).performClick()
        layOut()
        assertEquals("app.apk", rowName(0))

        @Suppress("DEPRECATION")
        fragment.onOptionsItemSelected(RoboMenuItem(android.R.id.home))
        cardNamed(R.id.cleanupList, activity.getString(R.string.analysis_cleanup_old)).performClick()
        layOut()
        assertEquals("stale.txt", rowName(0))
    }

    @Test
    fun tappingKindRowOpensKindPageAndFileOpensViewer() {
        launch()
        cardNamed(R.id.filesList, activity.getString(R.string.analysis_kind_image)).performClick()
        layOut()
        assertEquals(AnalysisPage.Kind("image"), viewModel.pages.single())
        assertEquals(activity.getString(R.string.analysis_kind_image), toolbarTitle())
        assertEquals("photo.jpg", rowName(0))
        recycler.findViewHolderForAdapterPosition(0)!!.itemView.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val started = shadowOf(activity).nextStartedActivity!!
        assertEquals(OpenFileActivity::class.java.name, started.component!!.className)
    }

    @Test
    fun intentPageOpensCleanupOnTopOfOverview() {
        launch(page = "large")
        assertEquals(listOf(AnalysisPage.Cleanup("large")), viewModel.pages)
        assertTrue(recycler.isVisible)
        assertFalse(overview.isVisible)
        assertEquals("big.bin", rowName(0))
        @Suppress("DEPRECATION")
        fragment.onOptionsItemSelected(RoboMenuItem(android.R.id.home))
        layOut()
        assertTrue(viewModel.pages.isEmpty())
        assertTrue(overview.isVisible)
    }

    @Test
    fun rescanShowsProgressThenResultsAgain() {
        launch()
        assertTrue(overview.isVisible)
        @Suppress("DEPRECATION")
        fragment.onOptionsItemSelected(RoboMenuItem(R.id.action_rescan))
        idleMainUntil { viewModel.state.value is AnalysisState.Scanning || viewModel.state.value is AnalysisState.Done }
        // A fresh scan clears pages and chart picks.
        assertTrue(viewModel.pages.isEmpty())
        idleMainUntil { viewModel.state.value is AnalysisState.Done }
        shadowOf(Looper.getMainLooper()).idle()
        layOut()
        assertTrue(overview.isVisible)
        assertFalse(scanView.isVisible)
    }

    @Test
    fun chooseStorageDialogListsVolumes() {
        launch()
        @Suppress("DEPRECATION")
        fragment.onOptionsItemSelected(RoboMenuItem(R.id.action_storage))
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = ShadowDialog.getLatestDialog()
        assertTrue(dialog.isShowing)
        dialog.dismiss()
    }

    @Test
    fun rotationKeepsDoneResultsAndOpenPage() {
        launch()
        cardNamed(R.id.cleanupList, activity.getString(R.string.analysis_cleanup_apks)).performClick()
        layOut()
        val before = (viewModel.state.value as AnalysisState.Done).result.files.size
        assertEquals(AnalysisPage.Cleanup("apks"), viewModel.pages.single())
        controller.recreate()
        shadowOf(Looper.getMainLooper()).idle()
        idleMainUntil { viewModel.state.value is AnalysisState.Done }
        layOut()
        assertEquals(before, (viewModel.state.value as AnalysisState.Done).result.files.size)
        assertEquals(listOf(AnalysisPage.Cleanup("apks")), viewModel.pages)
        assertTrue(recycler.isVisible)
        assertEquals("app.apk", rowName(0))
    }

    @Test
    fun selectAllOnCleanupPageFillsSelectionBar() {
        // Only "large" and "duplicates" are start pages; the large list holds just the sparse big.bin.
        launch(page = "large")
        layOut()
        @Suppress("DEPRECATION")
        fragment.onOptionsItemSelected(RoboMenuItem(R.id.action_select_all))
        layOut()
        assertEquals(setOf(File(root, "Download/big.bin").path), viewModel.selectedPaths)
        assertTrue(fragment.requireView().findViewById<View>(R.id.actionBar).isVisible)
    }

    @Test
    fun selectAllButNewestOnDuplicates() {
        launch(page = "duplicates")
        layOut()
        @Suppress("DEPRECATION")
        fragment.onOptionsItemSelected(RoboMenuItem(R.id.action_select_all_but_newest))
        assertEquals(1, viewModel.selectedPaths.size)
        val selectedName = File(viewModel.selectedPaths.single()).name
        assertTrue(selectedName == "a.bin" || selectedName == "b.bin")
    }

    @Test
    fun missingRootShowsFailedState() {
        val missing = File(folder.root, "not-mounted")
        launch(storage = missing)
        assertTrue(viewModel.state.value is AnalysisState.Failed)
        assertFalse(scanView.isVisible)
        assertFalse(overview.isVisible)
    }
}
