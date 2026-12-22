/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.player

import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.media3.exoplayer.ExoPlayer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Calls, other apps and navigation prompts take the audio focus; music pauses, ducks and comes back as it should. */
@RunWith(RobolectricTestRunner::class)
class AudioFocusControllerTest {
    private val context = RuntimeEnvironment.getApplication()
    private val audioManager = shadowOf(context.getSystemService(AudioManager::class.java))
    private val player = ExoPlayer.Builder(context).build()
    private val volumes = mutableListOf<Float>()
    private val focus = AudioFocusController(context, player, Handler(Looper.getMainLooper())) { volumes += it }

    @After
    fun tearDown() = player.release()

    private fun play() {
        player.play()
        assertTrue(focus.requestForPlayback())
    }

    @Test
    fun aCallPausesAndTheMusicComesBackAfterwards() {
        play()
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertFalse(player.playWhenReady)
        // The pause the call caused keeps the request, so the gain still arrives.
        focus.onPlaybackPaused()
        assertNull(audioManager.lastAbandonedAudioFocusRequest)
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(player.playWhenReady)
    }

    @Test
    fun aPauseByHandDuringTheCallIsNotUndoneByItsEnd() {
        play()
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        focus.onUserPause()
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(player.playWhenReady)
    }

    @Test
    fun anotherPlayerTakingOverStopsForGood() {
        play()
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertFalse(player.playWhenReady)
        focus.onPlaybackPaused()
        // Nothing left to wait for: the request is given back.
        assertTrue(audioManager.lastAbandonedAudioFocusRequest != null)
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(player.playWhenReady)
    }

    @Test
    fun aNavigationPromptDucksByDefaultAndPausesWhenSoChosen() {
        play()
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        // Android 8+ ducks by itself; Ordo keeps playing.
        assertTrue(player.playWhenReady)
        assertFalse(audioManager.lastAudioFocusRequest.audioFocusRequest.willPauseWhenDucked())

        // Switching to "pause" while playing asks again with the new wish.
        focus.setBehavior(AudioFocusBehavior.PAUSE)
        assertTrue(audioManager.lastAudioFocusRequest.audioFocusRequest.willPauseWhenDucked())
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertFalse(player.playWhenReady)
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(player.playWhenReady)
        assertEquals(1f, volumes.last())
    }

    @Test
    fun aDelayedGrantWaitsPausedAndThenPlays() {
        audioManager.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_DELAYED)
        player.play()
        assertFalse(focus.requestForPlayback())
        assertFalse(player.playWhenReady)
        focus.onPlaybackPaused()
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(player.playWhenReady)
    }

    @Test
    fun aRefusedRequestPausesAndNeverResumesByItself() {
        audioManager.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        player.play()
        assertFalse(focus.requestForPlayback())
        assertFalse(player.playWhenReady)
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(player.playWhenReady)
    }

    @Test
    fun askingTwiceWhileHoldingFocusAsksOnce() {
        play()
        val first = audioManager.lastAudioFocusRequest
        assertTrue(focus.requestForPlayback())
        assertTrue(first === audioManager.lastAudioFocusRequest)
        // The same behaviour again changes nothing.
        focus.setBehavior(AudioFocusBehavior.DUCK)
        assertTrue(first === audioManager.lastAudioFocusRequest)
    }
}
