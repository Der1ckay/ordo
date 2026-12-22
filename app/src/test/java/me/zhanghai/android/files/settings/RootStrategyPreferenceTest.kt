/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.commitNow
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.filejob.FileJob
import me.zhanghai.android.files.filejob.FileJobService
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.ui.MaterialPreferenceDialogFragmentCompat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import java.util.concurrent.CompletableFuture

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class RootStrategyPreferenceTest {
    private var controller: ActivityController<PreferenceScreenHostActivity>? = null
    private var service: ServiceController<FileJobService>? = null

    private val activity: PreferenceScreenHostActivity
        get() = controller!!.get()

    @After
    fun tearDown() {
        service?.destroy()
        service = null
        controller?.pause()?.stop()?.destroy()
    }

    private fun launch(): RootStrategyPreference {
        controller?.pause()?.stop()?.destroy()
        useRobolectricApplication()
        RuntimeEnvironment.getApplication().defaultPrefs().edit().remove(STRATEGY_KEY).commit()
        controller = launchPreferenceScreen(R.xml.settings_files)
        return hostOf(controller!!).findPreference(STRATEGY_KEY)!!
    }

    @Test
    fun valueAndSummaryArePersisted() {
        val preference = launch()
        assertEquals("1", preference.value)
        assertEquals("Automatic", preference.summary.toString())
        assertEquals("1", activity.defaultPrefs().getString(STRATEGY_KEY, null))

        preference.value = "0"
        idleMain()
        assertEquals("Normal access only", preference.summary.toString())
        assertEquals("0", activity.defaultPrefs().getString(STRATEGY_KEY, null))

        preference.value = "2"
        idleMain()
        assertEquals("Root access only", preference.summary.toString())
        assertEquals("2", activity.defaultPrefs().getString(STRATEGY_KEY, null))

        preference.value = "9"
        idleMain()
        assertEquals(activity.getString(androidx.preference.R.string.not_set), preference.summary.toString())
        assertEquals("9", preference.value)
    }

    @Test
    fun noRunningJobOpensTheMenuWithoutChangingTheValue() {
        val preference = launch()
        assertEquals(0, FileJobService.runningJobCount)
        bindMenu(preference)
        val before = preference.value

        preference.performClick()
        idleMain()

        assertNotNull(shadowOf(application).latestPopupWindow)
        assertEquals(before, preference.value)
        assertEquals("1", activity.defaultPrefs().getString(STRATEGY_KEY, null))
    }

    @Test
    fun runningJobShowsTheWarningAndDoesNotChangeTheValue() {
        val preference = launch()
        holdOneJob()
        val before = preference.value
        val expected = activity.resources.getQuantityString(
            R.plurals.settings_root_strategy_message_format, 1, 1
        )

        val dialog = clickForDialog(preference)

        assertEquals(before, preference.value)
        assertEquals(expected, preference.dialogMessage?.toString())
        val message = dialog.findViewById<TextView>(android.R.id.message)
        assertNotNull(message)
        assertEquals(expected, message!!.text.toString())
        assertEquals("1", activity.defaultPrefs().getString(STRATEGY_KEY, null))
    }

    @Test
    fun confirmationYesOpensTheMenuAndNoLeavesTheValue() {
        val preference = launch()
        bindMenu(preference)
        preference.dialogTitle = null
        preference.dialogMessage = "confirm?"
        preference.setPositiveButtonText(android.R.string.yes)
        preference.setNegativeButtonText(R.string.maybe_later)
        val before = preference.value
        val popupBefore = shadowOf(application).latestPopupWindow

        val declined = showConfirmation(preference)
        assertEquals(
            activity.getString(android.R.string.yes),
            declined.getButton(AlertDialog.BUTTON_POSITIVE)!!.text.toString()
        )
        assertEquals(
            activity.getString(R.string.maybe_later),
            declined.getButton(AlertDialog.BUTTON_NEGATIVE)!!.text.toString()
        )
        declined.clickButton(AlertDialog.BUTTON_NEGATIVE)
        assertEquals(before, preference.value)
        assertEquals(popupBefore, shadowOf(application).latestPopupWindow)

        val accepted = showConfirmation(preference)
        accepted.clickButton(AlertDialog.BUTTON_POSITIVE)
        assertEquals(before, preference.value)
        assertNotNull(shadowOf(application).latestPopupWindow)
    }

    @Test
    fun clickWithARunningJobAsksBeforeOpeningTheMenu() {
        val preference = launch()
        holdOneJob()
        bindMenu(preference)
        val before = preference.value
        val dialog = clickForDialog(preference)

        assertEquals(
            activity.getString(android.R.string.yes),
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)!!.text.toString()
        )
        assertEquals(
            activity.getString(R.string.maybe_later),
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)!!.text.toString()
        )
        dialog.clickButton(AlertDialog.BUTTON_NEGATIVE)
        assertEquals(before, preference.value)
        assertNull(shadowOf(application).latestPopupWindow)

        val again = clickForDialog(preference)
        again.clickButton(AlertDialog.BUTTON_POSITIVE)
        assertEquals(before, preference.value)
        assertNotNull(shadowOf(application).latestPopupWindow)
    }

    @Test
    fun rotationAndProcessDeathKeepTheStrategy() {
        val preference = launch()
        preference.value = "2"
        idleMain()

        controller!!.rotate()
        assertEquals("2", hostOf(controller!!).findPreference<RootStrategyPreference>(STRATEGY_KEY)!!.value)

        controller = relaunchFromSavedState(controller!!)
        val restored = hostOf(controller!!).findPreference<RootStrategyPreference>(STRATEGY_KEY)!!
        assertEquals("2", restored.value)
        assertEquals("Root access only", restored.summary.toString())
    }

    @Test
    fun allConstructorsCanHoldAStrategyValue() {
        launch()
        listOf(
            RootStrategyPreference(activity),
            RootStrategyPreference(activity, null),
            RootStrategyPreference(activity, null, 0),
            RootStrategyPreference(activity, null, 0, 0)
        ).forEachIndexed { index, preference ->
            preference.key = "ctor_root_$index"
            preference.entryValues = arrayOf("0", "1", "2")
            preference.entries = arrayOf("Normal access only", "Automatic", "Root access only")
            hostOf(controller!!).preferenceScreen.addPreference(preference)
            preference.value = "0"
            assertEquals("0", preference.value)
            assertEquals("0", activity.defaultPrefs().getString(preference.key, null))
        }
    }

    private fun bindMenu(preference: RootStrategyPreference) {
        preference.layoutResource = rikka.preference.simplemenu.R.layout.preference_simplemenu
        bindPreference(activity, preference)
    }

    private fun showConfirmation(preference: RootStrategyPreference): AlertDialog {
        val clazz = Class.forName("me.zhanghai.android.files.settings.RootStrategyPreference\$DialogFragment")
        val constructor = clazz.getDeclaredConstructor()
        constructor.isAccessible = true
        val fragment = constructor.newInstance() as DialogFragment
        fragment.arguments = Bundle().apply {
            putString(MaterialPreferenceDialogFragmentCompat.ARG_KEY, preference.key)
        }
        fragment.setTargetFragment(hostOf(controller!!), 0)
        val tag = "root-confirm-${confirmTag++}"
        hostOf(controller!!).parentFragmentManager.commitNow { add(fragment, tag) }
        idleMain()
        return fragment.dialog as AlertDialog
    }

    private fun holdOneJob() {
        service?.destroy()
        service = Robolectric.buildService(FileJobService::class.java).create()
        val field = FileJobService::class.java.getDeclaredField("runningJobs")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val jobs = field.get(service!!.get()) as MutableMap<FileJob, java.util.concurrent.Future<*>>
        jobs[object : FileJob() {
            override fun run() = Unit
        }] = CompletableFuture.completedFuture(Unit)
        assertEquals(1, FileJobService.runningJobCount)
    }

    companion object {
        private const val STRATEGY_KEY = "key_root_strategy"
    }

    private var confirmTag = 0
}
