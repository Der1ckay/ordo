/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import java.nio.charset.Charset
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.robolectric.RuntimeEnvironment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class CharsetPreferenceTest {
    private var controller: ActivityController<PreferenceScreenHostActivity>? = null

    private val activity: PreferenceScreenHostActivity
        get() = controller!!.get()

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
    }

    private fun launch(): CharsetPreference {
        controller?.pause()?.stop()?.destroy()
        useRobolectricApplication()
        RuntimeEnvironment.getApplication().defaultPrefs().edit().remove(CHARSET_KEY).commit()
        controller = launchPreferenceScreen(R.xml.settings_files)
        return hostOf(controller!!).findPreference(CHARSET_KEY)!!
    }

    @Test
    fun entriesAreTheAvailableCharsetsAndUtf8IsSelected() {
        val preference = launch()
        val charsets = Charset.availableCharsets()

        assertEquals(charsets.size, preference.entries!!.size)
        assertEquals(charsets.keys.toList(), preference.entryValues!!.map { it.toString() })
        assertTrue(preference.entryValues!!.any { it.toString() == "UTF-8" })
        assertEquals("UTF-8", preference.value)
        assertEquals(Charset.forName("UTF-8").displayName(), preference.summary.toString())
        assertEquals("UTF-8", activity.defaultPrefs().getString(CHARSET_KEY, null))
    }

    @Test
    fun unknownAndEmptyValuesSummarizeAsNotSetButStayStored() {
        val preference = launch()
        preference.value = "not-a-charset"
        idleMain()
        assertEquals("not-a-charset", preference.value)
        assertEquals(notSet(), preference.summary.toString())
        assertEquals("not-a-charset", activity.defaultPrefs().getString(CHARSET_KEY, null))

        preference.value = ""
        idleMain()
        assertEquals("", preference.value)
        assertEquals(notSet(), preference.summary.toString())
    }

    @Test
    fun dialogSelectsAnotherCharset() {
        val preference = launch()
        val other = Charset.availableCharsets().keys.first { it != "UTF-8" }
        val dialog = clickForDialog(preference)
        val list = dialog.listView!!
        val labels = (0 until list.count).map { list.adapter.getItem(it).toString() }
        assertTrue(labels.contains(Charset.forName("UTF-8").displayName()))

        val otherIndex = preference.entryValues!!.indexOfFirst { it.toString() == other }
        list.performItemClick(list.adapter.getView(otherIndex, null, list), otherIndex, otherIndex.toLong())
        idleMain()

        assertEquals(other, preference.value)
        assertEquals(Charset.forName(other).displayName(), preference.summary.toString())
        assertEquals(other, activity.defaultPrefs().getString(CHARSET_KEY, null))
    }

    @Test
    fun rotationAndProcessDeathKeepTheCharset() {
        val preference = launch()
        val other = Charset.availableCharsets().keys.first { it != "UTF-8" }
        preference.value = other
        idleMain()

        controller!!.rotate()
        assertEquals(other, hostOf(controller!!).findPreference<CharsetPreference>(CHARSET_KEY)!!.value)

        controller = relaunchFromSavedState(controller!!)
        val restored = hostOf(controller!!).findPreference<CharsetPreference>(CHARSET_KEY)!!
        assertEquals(other, restored.value)
        assertEquals(Charset.forName(other).displayName(), restored.summary.toString())
    }

    @Test
    fun allConstructorsFillEntriesFromTheCharsetMap() {
        launch()
        val expected = Charset.availableCharsets().size
        listOf(
            CharsetPreference(activity),
            CharsetPreference(activity, null),
            CharsetPreference(activity, null, 0),
            CharsetPreference(activity, null, 0, 0)
        ).forEach { preference ->
            assertEquals(expected, preference.entries!!.size)
            assertEquals(expected, preference.entryValues!!.size)
        }
    }

    private fun notSet(): String = activity.getString(androidx.preference.R.string.not_set)

    companion object {
        private const val CHARSET_KEY = "key_archive_file_name_encoding"
    }
}
