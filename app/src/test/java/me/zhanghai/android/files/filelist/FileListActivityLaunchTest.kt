/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.filelist

import android.content.Intent
import android.os.Looper
import androidx.fragment.app.FragmentActivity
import java8.nio.file.Paths
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.getArgs
import me.zhanghai.android.files.util.createIntent
import me.zhanghai.android.files.util.extraPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** FileListActivity hands the start intent to its fragment; an own start is told from a foreign one. */
@RunWith(RobolectricTestRunner::class)
class FileListActivityLaunchTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Before
    fun setUp() {
        useRobolectricApplication()
    }

    private fun fragmentOf(activity: FragmentActivity): FileListFragment =
        activity.supportFragmentManager.fragments.single { it is FileListFragment } as FileListFragment

    private fun args(fragment: FileListFragment): FileListFragment.Args =
        fragment.requireArguments().getArgs(FileListFragment.Args::class)

    @Test
    fun anOwnViewIntentPutsTheFolderAndTheOwnFlagIntoTheFragment() {
        val folder = temp.newFolder("shown")
        val intent = FileListActivity.createViewIntent(Paths.get(folder.path))
        val controller = Robolectric.buildActivity(FileListActivity::class.java, intent).create()
        shadowOf(Looper.getMainLooper()).idle()
        val fragmentArgs = args(fragmentOf(controller.get()))
        assertTrue(fragmentArgs.isOwnStart)
        assertFalse(fragmentArgs.intent.hasExtra(FileListOrigin.EXTRA))
        assertEquals(Paths.get(folder.path), fragmentArgs.intent.extraPath)
    }

    @Test
    fun aForeignIntentIsNotOwn() {
        val folder = temp.newFolder("foreign")
        val intent = FileListActivity::class.createIntent().setAction(Intent.ACTION_VIEW)
            .putExtra(FileListOrigin.EXTRA, "forged").apply { extraPath = Paths.get(folder.path) }
        val controller = Robolectric.buildActivity(FileListActivity::class.java, intent).create()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(args(fragmentOf(controller.get())).isOwnStart)
    }

    @Test
    fun anIntentWithoutAnyExtraStartsWithoutCrashing() {
        val controller = Robolectric.buildActivity(
            FileListActivity::class.java, FileListActivity::class.createIntent()
        ).create()
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(fragmentOf(controller.get()))
    }
}
