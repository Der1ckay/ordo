/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.player

import android.media.audiofx.DynamicsProcessing
import android.os.Handler
import android.os.Looper
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * The platform equalizer as the music hears it: gains glide instead of jumping, the effect is only switched in silence
 * or inside a short dip, and with everything off it is released again.
 */
@RunWith(RobolectricTestRunner::class)
class SoundEffectControllerTest {
    private var dips = 0
    private val controller = SoundEffectController(Handler(Looper.getMainLooper())) { action ->
        dips++
        action()
    }

    @After
    fun tearDown() = controller.release()

    private fun settle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))

    // Robolectric does not list DynamicsProcessing among its audio effects; the controller holds the one it made.
    private fun effect(): DynamicsProcessing = SoundEffectController::class.java.getDeclaredField("dynamicsProcessing")
        .apply { isAccessible = true }.get(controller) as DynamicsProcessing

    private fun band(index: Int) = effect().getPreEqBandByChannelIndex(0, index).gain

    private fun boosted(db: Float) =
        AudioSettings(equalizerEnabled = true, bandGainsDb = List(AudioSettings.BAND_COUNT) { if (it == 0) db else 0f })

    @Test
    fun aPresetGlidesInAndEverythingOffReleasesTheEffectInSilence() {
        controller.attach(42)
        val status = controller.status
        assertTrue(status.equalizerAvailable)
        assertTrue(status.usingDynamicsProcessing)
        assertTrue(status.inputGainAvailable)
        // Created off: "everything off" is bit-perfect.
        assertFalse(effect().enabled)

        controller.apply(boosted(12f))
        assertTrue(effect().enabled)
        // The first step is at most 1 dB, not the whole jump.
        assertTrue(band(0) in 0.1f..SoundEffectController.DB_MAX_STEP)
        settle()
        assertEquals(12f, band(0), 0f)
        assertEquals(0f, band(1), 0f)

        // While music plays, a neutral setting glides back but the effect stays on until the next silence.
        controller.setAudible(true)
        controller.apply(AudioSettings())
        settle()
        assertEquals(0f, band(0), 0f)
        assertTrue(effect().enabled)
        controller.setAudible(false)
        assertFalse(effect().enabled)
        assertEquals(0, dips)
    }

    @Test
    fun switchingTheEffectOnWhileMusicPlaysHappensInADip() {
        controller.attach(42)
        controller.setAudible(true)
        controller.apply(boosted(6f))
        assertEquals(1, dips)
        assertTrue(effect().enabled)
        // Already on: further changes need no dip.
        controller.apply(boosted(3f))
        assertEquals(1, dips)
        settle()
        assertEquals(3f, band(0), 0f)
    }

    @Test
    fun theEqualizerOffSwitchKeepsTheCurveButPlaysItFlat() {
        controller.attach(42)
        controller.apply(boosted(9f).copy(equalizerEnabled = false, preGainDb = 4f))
        settle()
        assertEquals(0f, band(0), 0f)
        // The pre-gain still applies, through the input gain of both channels.
        assertEquals(4f, effect().getInputGainByChannelIndex(0), 0f)
        assertEquals(4f, effect().getInputGainByChannelIndex(1), 0f)
    }

    @Test
    fun theBalanceTurnsOneSideDown() {
        controller.attach(42)
        controller.apply(AudioSettings(balance = 50))
        settle()
        // Right: the left channel goes down by up to 60 dB.
        assertEquals(-30f, effect().getInputGainByChannelIndex(0), 0f)
        assertEquals(0f, effect().getInputGainByChannelIndex(1), 0f)
        controller.apply(AudioSettings(balance = -100))
        settle()
        assertEquals(0f, effect().getInputGainByChannelIndex(0), 0f)
        assertEquals(-60f, effect().getInputGainByChannelIndex(1), 0f)
    }

    @Test
    fun theLimiterLeavesHeadroomWhenSomethingRaisesTheLevel() {
        controller.attach(42)
        assertEquals(-0.1f, effect().getLimiterByChannelIndex(0).threshold, 0f)
        controller.apply(AudioSettings(normalizationEnabled = true))
        assertEquals(-1f, effect().getLimiterByChannelIndex(0).threshold, 0f)
        controller.apply(boosted(-3f))
        assertEquals(-0.1f, effect().getLimiterByChannelIndex(0).threshold, 0f)
    }

    @Test
    fun clarityCompressesAndChangesWithItsLevel() {
        controller.attach(42)
        assertTrue(controller.status.clarityAvailable)
        controller.apply(AudioSettings(clarityEnabled = true, clarityLevel = 3))
        settle()
        val strong = effect().getMbcBandByChannelIndex(0, 1)
        assertTrue(strong.isEnabled)
        assertEquals(4f, strong.ratio, 0.001f)
        controller.apply(AudioSettings(clarityEnabled = true, clarityLevel = 1))
        settle()
        assertEquals(2f, effect().getMbcBandByChannelIndex(0, 1).ratio, 0.001f)
        controller.apply(AudioSettings())
        settle()
        assertFalse(effect().getMbcBandByChannelIndex(0, 1).isEnabled)
    }

    @Test
    fun noSessionMeansNoEffects() {
        controller.attach(0)
        assertFalse(controller.status.equalizerAvailable)
        controller.apply(boosted(6f))
        controller.attach(42)
        assertTrue(controller.status.equalizerAvailable)
        // The settings given before the session existed apply to the new effect.
        settle()
        assertEquals(6f, band(0), 0f)
        controller.release()
        assertFalse(controller.status.equalizerAvailable)
    }
}
