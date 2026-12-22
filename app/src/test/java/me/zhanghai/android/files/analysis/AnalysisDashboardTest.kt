/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.analysis

import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.widget.FrameLayout
import java.io.File
import me.zhanghai.android.files.R
import me.zhanghai.android.files.databinding.AnalysisOverviewBinding
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Labels, colours and chart picks of [AnalysisDashboard] with a real overview layout. */
@RunWith(RobolectricTestRunner::class)
class AnalysisDashboardTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var root: File
    private lateinit var binding: AnalysisOverviewBinding
    private lateinit var chart: ChartState
    private val opened = mutableListOf<AnalysisPage>()
    private val shown = mutableListOf<String>()

    private val context by lazy {
        ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MaterialFiles)
    }

    @Before
    fun setUp() {
        useRobolectricApplication()
        Settings.MOTION.putValue("off")
        root = folder.newFolder("dash")
        File(root, "DCIM").mkdirs()
        File(root, "DCIM/a.jpg").writeBytes(ByteArray(500))
        File(root, "Music").mkdirs()
        File(root, "Music/b.mp3").writeBytes(ByteArray(200))
        File(root, "Download").mkdirs()
        File(root, "Download/c.apk").writeBytes(ByteArray(100))
        File(root, "Android").mkdirs()
        File(root, "Android/x.bin").writeBytes(ByteArray(50))
        File(root, ".cache").mkdirs()
        File(root, ".cache/y.bin").writeBytes(ByteArray(40))
        binding = AnalysisOverviewBinding.inflate(LayoutInflater.from(context), FrameLayout(context), true)
        chart = ChartState()
        opened.clear()
        shown.clear()
    }

    private fun dashboard(): AnalysisDashboard = AnalysisDashboard(
        binding, chart,
        onChartChanged = {},
        onOpen = { opened += it },
        onShow = { shown += it },
        onPreview = {}
    )

    private fun insightsFor(dir: File): Pair<StorageInsights, List<FolderSize>> {
        val files = StorageAnalysis.scan(dir, { false }) {}
        val result = AnalysisResult(
            dir.path,
            StorageAnalysis.largeFiles(files),
            StorageAnalysis.duplicates(files),
            StorageAnalysis.oldFiles(files, System.currentTimeMillis()),
            StorageAnalysis.apkFiles(files),
            StorageAnalysis.folderSizes(dir.path, files),
            files
        )
        val insights = StorageInsights.compute(
            dir.path, files, result, total = 10_000L, free = 4_000L, trashBytes = 0L,
            now = System.currentTimeMillis()
        )
        return insights to result.folders
    }

    @Test
    fun companionLabelsAndColorsMatchKinds() {
        assertEquals(R.color.chart_kind_image, AnalysisDashboard.kindColor("image"))
        assertEquals(R.color.chart_kind_other, AnalysisDashboard.kindColor("unknown"))
        assertEquals(context.getString(R.string.analysis_kind_video), AnalysisDashboard.kindLabel(context, "video"))
        assertEquals(context.getString(R.string.analysis_kind_other), AnalysisDashboard.kindLabel(context, "xyz"))
        assertEquals(R.string.analysis_cleanup_duplicates, AnalysisDashboard.cleanupLabel("duplicates"))
        assertEquals(
            R.string.analysis_cleanup_empty_folders,
            AnalysisDashboard.cleanupLabel(StorageInsights.EMPTY_FOLDERS)
        )
        assertEquals(R.string.analysis_tab_folders, AnalysisDashboard.cleanupLabel("folders"))
        assertEquals(
            context.getString(R.string.analysis_folder_apps, "Android"),
            AnalysisDashboard.folderLabel(context, "Android")
        )
        assertEquals(
            context.getString(R.string.analysis_folder_hidden, ".cache"),
            AnalysisDashboard.folderLabel(context, ".cache")
        )
        assertEquals("DCIM", AnalysisDashboard.folderLabel(context, "DCIM"))
        assertNotNull(AnalysisDashboard.kindBadge(context, "image"))
        assertTrue(AnalysisDashboard.kindIcon("document") != 0)
    }

    @Test
    fun bindFillsCleanupAndKindRowsAndOpensPages() {
        val (insights, folders) = insightsFor(root)
        dashboard().bind(insights, folders, root.path, fromScan = false)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(binding.filesList.childCount > 0)
        val apkLabel = context.getString(R.string.analysis_cleanup_apks)
        val apkRow = (0 until binding.cleanupList.childCount)
            .map { binding.cleanupList.getChildAt(it) }
            .first { it.contentDescription?.toString()?.contains(apkLabel) == true }
        apkRow.performClick()
        assertEquals(listOf(AnalysisPage.Cleanup("apks")), opened)

        val imageLabel = context.getString(R.string.analysis_kind_image)
        val imageRow = (0 until binding.filesList.childCount)
            .map { binding.filesList.getChildAt(it) }
            .first { it.contentDescription?.toString()?.contains(imageLabel) == true }
        imageRow.performClick()
        assertEquals(AnalysisPage.Kind("image"), opened.last())
    }

    @Test
    fun clearPickClearsKindThenReturnsFalse() {
        val (insights, folders) = insightsFor(root)
        val dash = dashboard()
        dash.bind(insights, folders, root.path, fromScan = false)
        shadowOf(Looper.getMainLooper()).idle()
        chart.kind = "image"
        assertTrue(dash.clearPick())
        assertNull(chart.kind)
        assertFalse(dash.clearPick())
    }

    @Test
    fun clearPickUndoesDrill() {
        val (insights, folders) = insightsFor(root)
        val dash = dashboard()
        dash.bind(insights, folders, root.path, fromScan = false)
        shadowOf(Looper.getMainLooper()).idle()
        chart.drilled = true
        assertTrue(dash.clearPick())
        assertFalse(chart.drilled)
        assertFalse(dash.clearPick())
    }

    @Test
    fun ringSlotsMatchKindOrderAfterBind() {
        val (insights, folders) = insightsFor(root)
        val dash = dashboard()
        dash.bind(insights, folders, root.path, fromScan = false)
        shadowOf(Looper.getMainLooper()).idle()
        val (sweeps, colors) = dash.ringSlots()
        assertEquals(StorageInsights.KINDS.size + 1, sweeps.size)
        assertEquals(sweeps.size, colors.size)
    }

    @Test
    fun usageSystemRowOpensAppsScreen() {
        val (insights, folders) = insightsFor(root)
        dashboard().bind(insights, folders, root.path, fromScan = false)
        shadowOf(Looper.getMainLooper()).idle()
        val systemLabel = context.getString(R.string.analysis_kind_system)
        val systemRow = (0 until binding.usageLegend.childCount)
            .map { binding.usageLegend.getChildAt(it) }
            .first { it.contentDescription?.toString()?.contains(systemLabel) == true }
        systemRow.performClick()
        assertEquals(listOf("system"), shown)
    }

    @Test
    fun folderRowOpensFolderPage() {
        val (insights, folders) = insightsFor(root)
        assertTrue(folders.isNotEmpty())
        dashboard().bind(insights, folders, root.path, fromScan = false)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(binding.folderList.childCount > 0)
        binding.folderList.getChildAt(0).performClick()
        assertTrue(opened.single() is AnalysisPage.Folder)
    }
}
