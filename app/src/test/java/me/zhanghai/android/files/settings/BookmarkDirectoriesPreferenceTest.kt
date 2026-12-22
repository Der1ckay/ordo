/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.widget.TextView
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.compat.ListFormatterCompat
import me.zhanghai.android.files.filelist.name
import me.zhanghai.android.files.navigation.BookmarkDirectory
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class BookmarkDirectoriesPreferenceTest {
    private var controller: ActivityController<PreferenceScreenHostActivity>? = null

    private val activity: PreferenceScreenHostActivity
        get() = controller!!.get()

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
    }

    private fun launch(): BookmarkDirectoriesPreference {
        controller?.pause()?.stop()?.destroy()
        useRobolectricApplication()
        // Settings is a process singleton that keeps values of earlier tests; restore the shipped default.
        Settings.BOOKMARK_DIRECTORIES.putValue(
            listOf(
                BookmarkDirectory(
                    RuntimeEnvironment.getApplication()
                        .getString(R.string.settings_bookmark_directory_screenshots),
                    Paths.get("/storage/emulated/0/Pictures/Screenshots")
                )
            )
        )
        RuntimeEnvironment.getApplication().defaultPrefs().edit().remove(BOOKMARK_KEY).commit()
        controller = launchPreferenceScreen(R.xml.settings_storage)
        return hostOf(controller!!).preferenceScreen.getPreference(2) as BookmarkDirectoriesPreference
    }

    @Test
    fun summaryUsesCustomNamesFileNamesAndTheEmptyText() {
        val preference = launch()
        assertEquals(
            ListFormatterCompat.format(
                listOf(activity.getString(R.string.settings_bookmark_directory_screenshots))
            ),
            preference.summary.toString()
        )

        Settings.BOOKMARK_DIRECTORIES.putValue(emptyList())
        idleMain()
        assertEquals(
            activity.getString(R.string.settings_bookmark_directories_summary_empty),
            preference.summary.toString()
        )

        val named = Paths.get("/storage/emulated/0/Pictures/Camera")
        val unnamed = Paths.get("/storage/emulated/0/Download/Manuals")
        Settings.BOOKMARK_DIRECTORIES.putValue(
            listOf(
                BookmarkDirectory("Holiday", named),
                BookmarkDirectory(null, unnamed),
                BookmarkDirectory("", unnamed),
                BookmarkDirectory(" ", unnamed)
            )
        )
        idleMain()
        assertEquals(
            ListFormatterCompat.format(listOf("Holiday", unnamed.name, unnamed.name, " ")),
            preference.summary.toString()
        )
    }

    @Test
    fun veryLongNamesStayInTheSummaryAndTheRowEllipsizes() {
        val preference = launch()
        val longCustom = "B".repeat(240)
        val longFile = "f".repeat(180)
        val path = Paths.get("/storage/emulated/0/Pictures/$longFile")
        Settings.BOOKMARK_DIRECTORIES.putValue(
            listOf(BookmarkDirectory(longCustom, path), BookmarkDirectory(null, path))
        )
        idleMain()
        assertTrue(preference.summary.toString().contains(longCustom))
        assertTrue(preference.summary.toString().contains(path.name))
        assertEquals(longFile, path.name)

        val summary = bindPreference(activity, preference).findViewById(android.R.id.summary) as TextView
        assertEquals("END", TextView::class.java.getMethod("getEllipsize").invoke(summary).toString())
        assertTrue(summary.isSingleLine)
        assertTrue(summary.text.toString().contains(longCustom))
    }

    @Test
    fun detachStopsUpdatesUntilThePreferenceIsAttachedAgain() {
        val preference = launch()
        val screen = hostOf(controller!!).preferenceScreen
        Settings.BOOKMARK_DIRECTORIES.putValue(emptyList())
        idleMain()
        val before = preference.summary.toString()
        screen.removePreference(preference)

        Settings.BOOKMARK_DIRECTORIES.putValue(
            listOf(BookmarkDirectory("After", Paths.get("/storage/emulated/0/After")))
        )
        idleMain()
        assertEquals(before, preference.summary.toString())

        screen.addPreference(preference)
        idleMain()
        assertEquals(ListFormatterCompat.format(listOf("After")), preference.summary.toString())
    }

    @Test
    fun clickOpensTheBookmarkList() {
        val preference = launch()
        preference.performClick()
        idleMain()
        val started = shadowOf(activity).nextStartedActivity
        assertEquals(
            BookmarkDirectoryListActivity::class.java.name,
            started.component!!.className
        )
    }

    @Test
    fun rotationAndProcessDeathKeepTheSummary() {
        val preference = launch()
        Settings.BOOKMARK_DIRECTORIES.putValue(
            listOf(BookmarkDirectory("Kept", Paths.get("/storage/emulated/0/Kept")))
        )
        idleMain()
        val expected = preference.summary.toString()

        controller!!.rotate()
        val rotated = hostOf(controller!!).preferenceScreen.getPreference(2) as BookmarkDirectoriesPreference
        assertEquals(expected, rotated.summary.toString())

        controller = relaunchFromSavedState(controller!!)
        val restored = hostOf(controller!!).preferenceScreen.getPreference(2) as BookmarkDirectoriesPreference
        assertEquals(expected, restored.summary.toString())
    }

    @Test
    fun allConstructorsAreNotPersistent() {
        launch()
        listOf(
            BookmarkDirectoriesPreference(activity),
            BookmarkDirectoriesPreference(activity, null),
            BookmarkDirectoriesPreference(activity, null, 0),
            BookmarkDirectoriesPreference(activity, null, 0, 0)
        ).forEach { preference ->
            assertFalse(preference.isPersistent)
        }
    }

    companion object {
        private const val BOOKMARK_KEY = "key_bookmark_directories"
    }
}
