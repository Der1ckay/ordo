/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.player

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Duration
import kotlin.math.sin
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.AudioDeviceInfoBuilder

/**
 * The service with a song that really plays (a WAV served by a content provider): pulling the headphones pauses at
 * once, plugging them back in continues when the user asked for it, and a pause from the controls fades out.
 */
@RunWith(RobolectricTestRunner::class)
class AudioPlaybackServicePlayingTest {
    class WavProvider : ContentProvider() {
        override fun onCreate() = true
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
            ParcelFileDescriptor.open(wav, ParcelFileDescriptor.MODE_READ_ONLY)
        override fun getType(uri: Uri) = "audio/wav"
        override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
        override fun insert(uri: Uri, values: ContentValues?) = null
        override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<String>?) = 0
    }

    private val context = RuntimeEnvironment.getApplication()
    private lateinit var controller: ServiceController<AudioPlaybackService>
    private val audio by lazy { shadowOf(context.getSystemService(AudioManager::class.java)) }

    @Before
    fun setUp() {
        useRobolectricApplication()
        wav = File.createTempFile("tone", ".wav").apply { writeBytes(tone(seconds = 30)) }
        Robolectric.setupContentProvider(WavProvider::class.java, AUTHORITY)
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) runCatching { controller.destroy() }
        wav.delete()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun until(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out" }
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
        }
    }

    private fun playing(): Player {
        controller = Robolectric.buildService(AudioPlaybackService::class.java).create()
        idle()
        val own = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            context.packageName, 0, 10_000, 1_000_000, 1, false, android.os.Bundle.EMPTY, true
        )
        val player = controller.get().onGetSession(own).player
        player.setMediaItem(AudioPlaybackService.mediaItem("content://$AUTHORITY/tone.wav", "Tone"))
        player.prepare()
        player.play()
        until { player.isPlaying }
        return player
    }

    @Test
    fun pullingTheHeadphonesPausesAtOnceAndPluggingThemInContinues() {
        AudioSettingsStore.write(AudioSettings(resumeOnHeadphones = true))
        val player = playing()
        context.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        idle()
        assertFalse(player.playWhenReady)

        // Another device (a speaker) is not the headphones.
        audio.addOutputDevice(AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER).build(), true)
        idle()
        assertFalse(player.playWhenReady)
        audio.addOutputDevice(AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_WIRED_HEADPHONES).build(), true)
        idle()
        assertTrue(player.playWhenReady)
    }

    @Test
    fun headphonesDoNotStartMusicTheUserPausedByHand() {
        AudioSettingsStore.write(AudioSettings(resumeOnHeadphones = true))
        val player = playing()
        context.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        idle()
        // Played and paused again by hand meanwhile: the unplugging no longer counts.
        player.play()
        until { player.isPlaying }
        player.pause()
        until { !player.playWhenReady }
        audio.addOutputDevice(AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_WIRED_HEADPHONES).build(), true)
        idle()
        assertFalse(player.playWhenReady)
    }

    @Test
    fun withoutTheSettingHeadphonesDoNotResume() {
        AudioSettingsStore.write(AudioSettings(resumeOnHeadphones = false))
        val player = playing()
        context.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        idle()
        audio.addOutputDevice(AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_WIRED_HEADPHONES).build(), true)
        idle()
        assertFalse(player.playWhenReady)
    }

    @Test
    fun aPauseFromTheControlsFadesOutFirst() {
        val player = playing()
        player.pause()
        // The fade is still running: the player itself has not paused yet.
        assertTrue(player.playWhenReady)
        until { !player.playWhenReady }
        assertTrue(player.volume > 0.99f)
    }

    companion object {
        private const val AUTHORITY = "me.zhanghai.android.files.test.wav"
        private lateinit var wav: File

        /** 16-bit stereo PCM at 44.1 kHz: a quiet 440 Hz tone. */
        fun tone(seconds: Int): ByteArray {
            val frames = 44_100 * seconds
            val data = 4 * frames
            val buffer = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
            buffer.put("RIFF".toByteArray()).putInt(36 + data).put("WAVE".toByteArray())
            buffer.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(44_100).putInt(44_100 * 4)
                .putShort(4).putShort(16)
            buffer.put("data".toByteArray()).putInt(data)
            for (frame in 0 until frames) {
                val sample = (sin(2 * Math.PI * 440 * frame / 44_100) * 3_000).toInt().toShort()
                buffer.putShort(sample).putShort(sample)
            }
            return buffer.array()
        }
    }
}
