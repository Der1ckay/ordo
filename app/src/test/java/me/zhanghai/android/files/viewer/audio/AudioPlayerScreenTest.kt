/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.audio

import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import java.time.Duration
import me.zhanghai.android.files.R
import me.zhanghai.android.files.player.AudioSettingsStore
import me.zhanghai.android.files.player.EqualizerPreset
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.theme.night.NightModeHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

/** The music player screen without a playback service, and its Sound sheet writing the settings. */
@RunWith(RobolectricTestRunner::class)
class AudioPlayerScreenTest {
    private val controllers = mutableListOf<ActivityController<AudioPlayerActivity>>()

    @Before
    fun setUp() {
        useRobolectricApplication()
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
        // Robolectric connects every bound service with a null name, which Media3 rejects; this one never answers.
        RuntimeEnvironment.getApplication().let {
            shadowOf(it).setComponentNameAndServiceForBindService(
                android.content.ComponentName(it, me.zhanghai.android.files.player.AudioPlaybackService::class.java),
                android.os.Binder()
            )
        }
    }

    @After
    fun tearDown() {
        controllers.forEach { runCatching { it.pause().stop().destroy() } }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))

    private fun intent() = AudioPlayerActivity.createSessionIntent(RuntimeEnvironment.getApplication())

    private fun launch(intent: Intent): AudioPlayerActivity {
        val controller = Robolectric.buildActivity(AudioPlayerActivity::class.java, intent).setup()
        controllers += controller
        idle()
        return controller.get()
    }

    private fun AudioPlayerActivity.soundSheet(): AudioSoundSettingsSheet =
        supportFragmentManager.findFragmentByTag(AudioSoundSettingsSheet.TAG) as AudioSoundSettingsSheet

    @Test
    fun theSessionIntentOpensThePlayerWithoutAQueue() {
        val activity = launch(intent())
        assertFalse(activity.isFinishing)
        // Without a connection the controls do nothing, and nothing crashes.
        for (id in listOf(R.id.playPause, R.id.previous, R.id.next)) {
            activity.findViewById<View>(id)?.performClick()
            idle()
        }
        assertFalse(activity.isFinishing)
    }

    @Test
    fun aForeignUriIsRefused() {
        val controller = Robolectric.buildActivity(
            AudioPlayerActivity::class.java, intent().setData(Uri.parse("file:///sdcard/Music/a.mp3"))
        ).create()
        assertTrue(controller.get().isFinishing)
    }

    @Test
    fun theSoundSheetOpensOverThePlayerAndItsPresetsSetTheCurve() {
        val activity = launch(AudioPlayerActivity.withSoundSheet(intent(), sleepTimer = false))
        val view = activity.soundSheet().requireView()
        val presets = view.findViewById<ViewGroup>(R.id.presets)
        EqualizerPreset.entries.forEachIndexed { index, preset ->
            if (preset == EqualizerPreset.CUSTOM) return@forEachIndexed
            presets.getChildAt(index).performClick()
            idle()
            val settings = AudioSettingsStore.read()
            assertEquals(preset, settings.preset)
            assertEquals(preset.gainsDb, settings.bandGainsDb)
        }
        view.findViewById<CompoundButton>(R.id.equalizerEnabled).isChecked = !AudioSettingsStore.read().equalizerEnabled
        idle()
        assertTrue(AudioSettingsStore.read().equalizerEnabled)
        // Fine tuning opens its band steppers.
        view.findViewById<View>(R.id.fineTuneToggle).performClick()
        idle()
        assertTrue(view.findViewById<View>(R.id.fineTuneContent).isShown)
        view.findViewById<View>(R.id.close).performClick()
        idle()
        assertTrue(activity.supportFragmentManager.findFragmentByTag(AudioSoundSettingsSheet.TAG)?.isAdded != true)
    }

    @Test
    fun theSleepTimerVariantShowsTheTimer() {
        val activity = launch(AudioPlayerActivity.withSoundSheet(intent(), sleepTimer = true))
        val sleep = activity.soundSheet().requireView().findViewById<ViewGroup>(R.id.sleepOptions)
        assertNotNull(sleep)
        assertTrue(sleep.childCount > 0)
    }
}
