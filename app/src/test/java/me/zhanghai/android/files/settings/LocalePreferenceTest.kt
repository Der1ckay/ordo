/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.net.Uri
import androidx.core.app.LocaleManagerCompat
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.toList
import androidx.preference.Preference
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class LocalePreferenceTest {
    private var controller: ActivityController<PreferenceScreenHostActivity>? = null

    private val activity: PreferenceScreenHostActivity
        get() = controller!!.get()

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
    }

    private fun launch(): LocalePreference {
        controller?.pause()?.stop()?.destroy()
        useRobolectricApplication()
        RuntimeEnvironment.getApplication().defaultPrefs().edit().remove(LOCALE_KEY).commit()
        controller = launchPreferenceScreen(0)
        val preference = LocalePreference(activity)
        preference.key = LOCALE_KEY
        hostOf(controller!!).preferenceScreen.addPreference(preference)
        return preference
    }

    @Test
    fun summaryIsTheAppLocaleAndClickOpensSystemSettings() {
        val preference = launch()
        assertEquals(expectedSummary(), preference.summary.toString())
        assertEquals("", preference.readPersisted("ignored"))
        val intent = preference.intent!!
        assertEquals(android.provider.Settings.ACTION_APP_LOCALE_SETTINGS, intent.action)
        assertEquals(Uri.fromParts("package", activity.packageName, null), intent.data)

        ShadowDialog.reset()
        preference.performClick()
        idleMain()

        assertNull(ShadowDialog.getLatestDialog())
        val started = shadowOf(activity).nextStartedActivity!!
        assertEquals(android.provider.Settings.ACTION_APP_LOCALE_SETTINGS, started.action)
        assertEquals(Uri.fromParts("package", activity.packageName, null), started.data)
    }

    @Test
    fun persistStringIsRejectedOnApi33() {
        val preference = launch()
        try {
            preference.writePersisted("de")
            fail("persistString must refuse to write an app locale on API 33")
        } catch (e: java.lang.reflect.InvocationTargetException) {
            assertTrue(e.cause is IllegalStateException)
            assertEquals("", preference.readPersisted(null))
            assertNull(activity.defaultPrefs().getString(LOCALE_KEY, null))
        }
    }

    @Test
    fun notifyChangedKeepsTheSummary() {
        val preference = launch()
        val before = preference.summary.toString()
        preference.notifyChanged()
        idleMain()
        assertEquals(before, preference.summary.toString())
        assertEquals(expectedSummary(), before)
    }

    @Test
    fun rotationStillShowsTheCurrentLocale() {
        launch()
        controller!!.rotate()
        val preference = LocalePreference(activity)
        preference.key = LOCALE_KEY
        hostOf(controller!!).preferenceScreen.addPreference(preference)
        assertEquals(expectedSummary(), preference.summary.toString())
        assertNull(activity.defaultPrefs().getString(LOCALE_KEY, null))
    }

    @Test
    fun allConstructorsPointAtSystemLocaleSettings() {
        launch()
        listOf(
            LocalePreference(activity),
            LocalePreference(activity, null),
            LocalePreference(activity, null, 0),
            LocalePreference(activity, null, 0, 0)
        ).forEach { preference ->
            val intent = preference.intent!!
            assertEquals(android.provider.Settings.ACTION_APP_LOCALE_SETTINGS, intent.action)
            assertEquals(Uri.fromParts("package", activity.packageName, null), intent.data)
            assertEquals(expectedSummary(), preference.summary.toString())
        }
    }

    @Config(sdk = [32])
    @Test
    fun api32BuildsASystemDefaultEntry() {
        useRobolectricApplication()
        val context = RuntimeEnvironment.getApplication()
        val preference = LocalePreference(context)
        assertEquals(context.getString(R.string.system_default), preference.entries!!.first().toString())
        assertEquals("", preference.entryValues!!.first().toString())
    }

    private fun Preference.readPersisted(default: String?): String =
        Preference::class.java.getDeclaredMethod("getPersistedString", String::class.java)
            .apply { isAccessible = true }.invoke(this, default) as String

    private fun Preference.writePersisted(value: String?): Boolean =
        Preference::class.java.getDeclaredMethod("persistString", String::class.java)
            .apply { isAccessible = true }.invoke(this, value) as Boolean

    @Suppress("DEPRECATION")
    private fun expectedSummary(): String {
        val locale = LocaleManagerCompat.getApplicationLocales(application).toList().firstOrNull()
        return locale?.getDisplayName(locale)?.capitalize(locale)
            ?: activity.getString(R.string.system_default)
    }

    companion object {
        private const val LOCALE_KEY = "key_locale"
    }
}
