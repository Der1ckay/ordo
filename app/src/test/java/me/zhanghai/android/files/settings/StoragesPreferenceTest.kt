/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.content.pm.PackageManager
import android.widget.TextView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.compat.ListFormatterCompat
import me.zhanghai.android.files.storage.FileSystemRoot
import me.zhanghai.android.files.storage.StorageListActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class StoragesPreferenceTest {
    private var controller: ActivityController<PreferenceScreenHostActivity>? = null

    private val activity: PreferenceScreenHostActivity
        get() = controller!!.get()

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
    }

    private fun launch(): StoragesPreference {
        controller?.pause()?.stop()?.destroy()
        controller = launchPreferenceScreen(R.xml.settings_storage)
        return hostOf(controller!!).preferenceScreen.getPreference(0) as StoragesPreference
    }

    @Test
    fun summaryListsVisibleNamesAndRestoresTheEmptyText() {
        val preference = launch()
        assertEquals(formatted("Root"), preference.summary.toString())

        Settings.STORAGES.putValue(emptyList())
        idleMain()
        assertEquals(activity.getString(R.string.settings_storages_summary_empty), preference.summary.toString())

        Settings.STORAGES.putValue(
            listOf(
                FileSystemRoot("Hidden", false),
                FileSystemRoot(null, true),
                FileSystemRoot("", true),
                FileSystemRoot(" ", true)
            )
        )
        idleMain()
        assertEquals(formatted("Root", "Root", " "), preference.summary.toString())
        assertFalse(preference.summary.toString().contains("Hidden"))
    }

    @Test
    fun aVeryLongNameStaysInTheSummaryAndTheRowEllipsizes() {
        val preference = launch()
        val longName = "S".repeat(240)
        Settings.STORAGES.putValue(listOf(FileSystemRoot(longName, true)))
        idleMain()
        assertTrue(preference.summary.toString().contains(longName))

        val holder = bindPreference(activity, preference)
        val summary = holder.findViewById(android.R.id.summary) as TextView
        assertEquals("END", TextView::class.java.getMethod("getEllipsize").invoke(summary).toString())
        assertTrue(summary.isSingleLine)
        assertTrue(summary.text.toString().contains(longName))
    }

    @Test
    fun detachStopsUpdatesUntilThePreferenceIsAttachedAgain() {
        val preference = launch()
        val screen = hostOf(controller!!).preferenceScreen
        val before = preference.summary.toString()
        screen.removePreference(preference)

        Settings.STORAGES.putValue(listOf(FileSystemRoot("After detach", true)))
        idleMain()
        assertEquals(before, preference.summary.toString())

        screen.addPreference(preference)
        idleMain()
        assertEquals(formatted("After detach"), preference.summary.toString())
    }

    @Test
    fun clickOpensTheStorageListEvenWithoutStoragePermission() {
        val preference = launch()
        shadowOf(application).denyPermissions(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        assertEquals(
            PackageManager.PERMISSION_DENIED,
            activity.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        )

        preference.performClick()
        idleMain()
        val started = shadowOf(activity).nextStartedActivity
        assertEquals(StorageListActivity::class.java.name, started.component!!.className)
    }

    @Test
    fun rotationAndProcessDeathKeepTheSummary() {
        val preference = launch()
        Settings.STORAGES.putValue(listOf(FileSystemRoot("Kept", true), FileSystemRoot("Other", true)))
        idleMain()
        val expected = preference.summary.toString()
        assertEquals(formatted("Kept", "Other"), expected)

        controller!!.rotate()
        val rotated = hostOf(controller!!).preferenceScreen.getPreference(0) as StoragesPreference
        assertEquals(expected, rotated.summary.toString())

        controller = relaunchFromSavedState(controller!!)
        val restored = hostOf(controller!!).preferenceScreen.getPreference(0) as StoragesPreference
        assertEquals(expected, restored.summary.toString())
    }

    @Test
    fun allConstructorsAreNotPersistent() {
        launch()
        listOf(
            StoragesPreference(activity),
            StoragesPreference(activity, null),
            StoragesPreference(activity, null, 0),
            StoragesPreference(activity, null, 0, 0)
        ).forEach { preference ->
            assertFalse(preference.isPersistent)
        }
    }

    private fun formatted(vararg names: String): String = ListFormatterCompat.format(names.toList())
}
