/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.app.Activity
import android.content.Intent
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.filelist.toUserFriendlyString
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.extraPath
import me.zhanghai.android.files.util.valueCompat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class DefaultDirectoryPreferenceTest {
    private var controller: ActivityController<PreferenceScreenHostActivity>? = null

    private val activity: PreferenceScreenHostActivity
        get() = controller!!.get()

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
    }

    /** The singleton LiveData keeps the SharedPreferences of the first test's application, so read those. */
    private fun liveDataPrefs(): android.content.SharedPreferences {
        val field = SettingLiveData::class.java.getDeclaredField("sharedPreferences")
        field.isAccessible = true
        return field.get(Settings.FILE_LIST_DEFAULT_DIRECTORY) as android.content.SharedPreferences
    }

    private fun storedDirectory(): String? = liveDataPrefs().getString(DIRECTORY_KEY, null)

    private fun launch(): DefaultDirectoryPreference {
        controller?.pause()?.stop()?.destroy()
        useRobolectricApplication()
        RuntimeEnvironment.getApplication().defaultPrefs().edit().remove(DIRECTORY_KEY).commit()
        liveDataPrefs().edit().remove(DIRECTORY_KEY).commit()
        controller = launchPreferenceScreen(R.xml.settings_files)
        return hostOf(controller!!).findPreference(DIRECTORY_KEY)!!
    }

    @Test
    fun pathAndSummaryFollowTheSetting() {
        val preference = launch()
        val initial = preference.path
        assertEquals(Settings.FILE_LIST_DEFAULT_DIRECTORY.valueCompat, initial)
        assertEquals(initial.toUserFriendlyString(), preference.summary.toString())
        assertNull(storedDirectory())

        val picked = Paths.get("/storage/emulated/0/OrdoDefault")
        preference.path = picked
        idleMain()
        assertEquals(picked, preference.path)
        assertEquals(picked, Settings.FILE_LIST_DEFAULT_DIRECTORY.valueCompat)
        assertEquals(picked.toUserFriendlyString(), preference.summary.toString())
        assertNotNull(storedDirectory())
    }

    @Test
    fun assigningTheSamePathDoesNotRewriteTheStoredValue() {
        val preference = launch()
        val picked = Paths.get("/storage/emulated/0/OrdoSame")
        preference.path = picked
        idleMain()
        val stored = storedDirectory()

        preference.path = Paths.get("/storage/emulated/0/OrdoSame")
        idleMain()

        assertEquals(stored, storedDirectory())
        assertEquals(picked, Settings.FILE_LIST_DEFAULT_DIRECTORY.valueCompat)
    }

    @Test
    fun pickerResultUpdatesTheSetting() {
        val preference = launch()
        val code = preference.key.hashCode() and 0xFFFF
        preference.performClick()
        idleMain()
        val started = shadowOf(activity).nextStartedActivityForResult!!.intent
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, started.action)
        assertEquals(preference.path, started.extraPath)

        val picked = Paths.get("/storage/emulated/0/" + "d".repeat(180))
        val unchanged = preference.path
        hostOf(controller!!).onActivityResult(
            code xor 1,
            Activity.RESULT_OK,
            Intent().apply { extraPath = picked }
        )
        assertEquals(unchanged, preference.path)
        hostOf(controller!!).onActivityResult(code, Activity.RESULT_CANCELED, Intent().apply { extraPath = picked })
        assertEquals(unchanged, preference.path)

        hostOf(controller!!).onActivityResult(code, Activity.RESULT_OK, Intent().apply { extraPath = picked })
        idleMain()
        assertEquals(picked, preference.path)
        assertEquals(picked, Settings.FILE_LIST_DEFAULT_DIRECTORY.valueCompat)
        assertEquals(picked.toUserFriendlyString(), preference.summary.toString())
    }

    @Test
    fun rootPathSummarizesAsRoot() {
        val preference = launch()
        preference.path = Paths.get("/")
        idleMain()
        assertEquals(activity.getString(R.string.storage_file_system_root_title), preference.summary.toString())
    }

    @Test
    fun rotationAndProcessDeathKeepTheDirectory() {
        val preference = launch()
        val picked = Paths.get("/storage/emulated/0/OrdoKept")
        preference.path = picked
        idleMain()

        controller!!.rotate()
        val rotated = hostOf(controller!!).findPreference<DefaultDirectoryPreference>(DIRECTORY_KEY)!!
        assertEquals(picked, rotated.path)
        assertEquals(picked.toUserFriendlyString(), rotated.summary.toString())

        controller = relaunchFromSavedState(controller!!)
        val restored = hostOf(controller!!).findPreference<DefaultDirectoryPreference>(DIRECTORY_KEY)!!
        assertEquals(picked, restored.path)
        assertEquals(picked, Settings.FILE_LIST_DEFAULT_DIRECTORY.valueCompat)
    }

    @Test
    fun allConstructorsReadTheSetting() {
        launch()
        val path = Paths.get("/storage/emulated/0/OrdoCtor")
        Settings.FILE_LIST_DEFAULT_DIRECTORY.putValue(path)
        idleMain()
        listOf(
            DefaultDirectoryPreference(activity),
            DefaultDirectoryPreference(activity, null),
            DefaultDirectoryPreference(activity, null, 0),
            DefaultDirectoryPreference(activity, null, 0, 0)
        ).forEach { preference ->
            assertEquals(path, preference.path)
        }
    }

    companion object {
        private const val DIRECTORY_KEY = "key_file_list_default_directory"
    }
}
