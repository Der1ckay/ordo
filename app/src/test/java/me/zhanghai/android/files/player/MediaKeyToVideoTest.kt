/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.player

import android.content.Intent
import android.view.KeyEvent
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import me.zhanghai.android.files.viewer.video.background.VideoBackground
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * #303: a media key Android hands to Ordo's receiver (no media button session) goes to the open video, not to Ordo
 * Music. Robolectric's MediaSession has no binder back to the session, so the video pausing is checked on a device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MediaKeyToVideoTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun press(keyCode: Int) = OrdoMediaButtonReceiver().onReceive(
        context,
        Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
    )

    @Test
    fun playKeyResumesMusicOnlyWhileNoVideoIsOpen() {
        PlaybackStateStore(context).writeQueue(listOf("smb://nas/music/song.mp3"))
        val player = ExoPlayer.Builder(context).build()
        val session = MediaSession.Builder(context, player).setId("video.test").build()
        try {
            press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            assertEquals(
                AudioPlaybackService::class.java.name, shadowOf(context).nextStartedService?.component?.className
            )

            VideoBackground.mediaKeySession = session
            press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            assertNull(shadowOf(context).nextStartedService)
        } finally {
            VideoBackground.mediaKeySession = null
            session.release()
            player.release()
        }
    }

    // The music session's own callback hands keys over the same way (the music session kept the keys, Tab S9).
    @Test
    fun sendToVideoTakesOnlyMediaKeysAndOnlyWhileAVideoIsOpen() {
        val key = Intent(Intent.ACTION_MEDIA_BUTTON)
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
        val player = ExoPlayer.Builder(context).build()
        val session = MediaSession.Builder(context, player).setId("video.test2").build()
        try {
            assertFalse(OrdoMediaButtonReceiver.sendToVideo(context, key))
            VideoBackground.mediaKeySession = session
            assertTrue(OrdoMediaButtonReceiver.sendToVideo(context, key))
            assertFalse(OrdoMediaButtonReceiver.sendToVideo(context, Intent(Intent.ACTION_VIEW)))
            assertFalse(OrdoMediaButtonReceiver.sendToVideo(context, Intent(Intent.ACTION_MEDIA_BUTTON)))
        } finally {
            VideoBackground.mediaKeySession = null
            session.release()
            player.release()
        }
    }
}
