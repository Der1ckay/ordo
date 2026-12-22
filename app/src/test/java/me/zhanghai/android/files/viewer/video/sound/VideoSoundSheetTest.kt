/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.video.sound

import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.TextView
import androidx.media3.ui.PlayerView
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.chip.Chip
import java.time.Duration
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.player.EqualizerPreset
import me.zhanghai.android.files.player.LoudnessTarget
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.theme.night.NightModeHelper
import me.zhanghai.android.files.viewer.video.VideoPlayerActivity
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

/** The video player's sound sheet: every control lands in the sound engine's settings, and the sheet shows them. */
@RunWith(RobolectricTestRunner::class)
class VideoSoundSheetTest {
    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var controller: ActivityController<VideoPlayerActivity>
    private val activity: VideoPlayerActivity get() = controller.get()
    private lateinit var engine: VideoSoundEngine
    private lateinit var sheet: View

    @Before
    fun setUp() {
        useRobolectricApplication()
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
        val film = Paths.get(temp.newFile("Urlaub.mp4").path)
        val intent = Intent(RuntimeEnvironment.getApplication(), VideoPlayerActivity::class.java)
        VideoPlayerActivity.putExtras(intent, listOf(film), 0)
        controller = Robolectric.buildActivity(VideoPlayerActivity::class.java, intent).setup()
        waitFor("the player") { activity.findViewById<PlayerView>(R.id.playerView).player != null }
        engine = activity.videoSound!!
        VideoSoundSheet.show(activity)
        idle()
        sheet = (activity.supportFragmentManager.findFragmentByTag("video_sound") as VideoSoundSheet).requireView()
    }

    @After
    fun tearDown() {
        runCatching { controller.pause().stop().destroy() }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out: $what" }
            idle()
            Thread.sleep(5)
        }
    }

    private fun <T : View> find(id: Int): T = sheet.findViewById(id)

    private fun toggle(row: Int): CompoundButton = find<View>(row).findViewById(R.id.toggle)

    private fun click(id: Int) {
        find<View>(id).performClick()
        idle()
    }

    private fun check(group: Int, button: Int) {
        find<MaterialButtonToggleGroup>(group).check(button)
        idle()
    }

    private fun chip(text: Int): Chip {
        val presets = find<ViewGroup>(R.id.presets)
        return (0 until presets.childCount).map { presets.getChildAt(it) as Chip }
            .first { it.text == activity.getString(text) }
    }

    @Test
    fun aPresetSwitchesTheEqualizerOnAndResetFlattensIt() {
        chip(R.string.audio_preset_bass).performClick()
        idle()
        assertEquals(EqualizerPreset.BASS, engine.settings.klang.preset)
        assertTrue(engine.settings.klang.equalizerEnabled)
        assertTrue(find<CompoundButton>(R.id.equalizerEnabled).isChecked)
        assertTrue(chip(R.string.audio_preset_bass).isChecked)
        assertTrue(find<View>(R.id.equalizerReset).isVisible())

        click(R.id.equalizerReset)
        assertEquals(EqualizerPreset.FLAT, engine.settings.klang.preset)
        assertEquals(EqualizerPreset.FLAT.gainsDb, engine.settings.klang.bandGainsDb)
        assertFalse(find<View>(R.id.equalizerReset).isVisible())

        find<CompoundButton>(R.id.equalizerEnabled).isChecked = false
        idle()
        assertFalse(engine.settings.klang.equalizerEnabled)
    }

    private fun View.isVisible() = visibility == View.VISIBLE

    @Test
    fun dialogNightAndLevellingGoIntoTheEngine() {
        click(R.id.dialogRow)
        assertEquals(VideoSoundMath.DIALOG_LIGHT, engine.settings.dialogLevel)
        assertTrue(toggle(R.id.dialogRow).isChecked)
        check(R.id.dialogGroup, R.id.dialogStrong)
        assertEquals(VideoSoundMath.DIALOG_STRONG, engine.settings.dialogLevel)

        click(R.id.nightRow)
        assertTrue(engine.settings.nightMode)
        // Strong dialog and night mode are "Understand better".
        assertTrue(engine.understandBetter)
        click(R.id.understand)
        assertFalse(engine.understandBetter)
        assertEquals(VideoSoundMath.DIALOG_OFF, engine.settings.dialogLevel)
        assertFalse(toggle(R.id.nightRow).isChecked)
        click(R.id.understand)
        assertTrue(engine.understandBetter)

        click(R.id.levelRow)
        assertTrue(engine.settings.klang.normalizationEnabled)
        check(R.id.levelTargetGroup, R.id.levelTargetOnTheGo)
        assertEquals(LoudnessTarget.ON_THE_GO, engine.settings.klang.loudnessTarget)
        check(R.id.levelTargetGroup, R.id.levelTargetOriginal)
        assertEquals(LoudnessTarget.ORIGINAL, engine.settings.klang.loudnessTarget)
    }

    @Test
    fun bassMonoAndBalanceGoIntoTheEngine() {
        click(R.id.bassRow)
        assertTrue(engine.settings.klang.bassBoostEnabled)
        assertEquals(VideoSoundMath.bassStrength(2), engine.settings.klang.bassBoostStrength)
        check(R.id.bassGroup, R.id.bassStrong)
        assertEquals(VideoSoundMath.bassStrength(3), engine.settings.klang.bassBoostStrength)
        check(R.id.bassGroup, R.id.bassLight)
        assertEquals(VideoSoundMath.bassStrength(1), engine.settings.klang.bassBoostStrength)

        click(R.id.monoRow)
        assertTrue(engine.settings.klang.mono)

        val stepper = find<View>(R.id.balanceStepper)
        stepper.findViewById<View>(R.id.stepPlus).performClick()
        stepper.findViewById<View>(R.id.stepPlus).performClick()
        idle()
        assertEquals(20, engine.settings.klang.balance)
        stepper.findViewById<View>(R.id.stepMinus).performClick()
        idle()
        assertEquals(10, engine.settings.klang.balance)
        val value = stepper.findViewById<TextView>(R.id.stepValue)
        value.performClick()
        idle()
        assertEquals(0, engine.settings.klang.balance)
    }

    @Test
    fun aChangeFromElsewhereShowsInTheOpenSheet() {
        engine.setUnderstandBetter(true)
        engine.onChanged!!.invoke()
        idle()
        assertTrue(toggle(R.id.dialogRow).isChecked)
        assertTrue(toggle(R.id.nightRow).isChecked)
    }
}
