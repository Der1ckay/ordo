/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.video

import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import android.view.ViewGroup
import android.widget.TextView
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.mediacodec.MediaCodecRenderer
import androidx.media3.ui.PlayerView
import java.time.Duration
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.theme.night.NightModeHelper
import org.junit.After
import org.junit.Assert.assertEquals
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

/**
 * The video player screen's swipes (brightness of the window, media volume, seek with a preview, hold for 2×), the
 * error message for what went wrong, and the switch away from a sound track the device cannot decode.
 */
@RunWith(RobolectricTestRunner::class)
class VideoPlayerGestureTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val controllers = mutableListOf<ActivityController<VideoPlayerActivity>>()
    private lateinit var activity: VideoPlayerActivity
    private lateinit var player: Player
    private lateinit var gestures: VideoControls.GestureHandler

    @Before
    fun setUp() {
        useRobolectricApplication()
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
        activity = launch()
        player = activity.findViewById<PlayerView>(R.id.playerView).player!!
        gestures = VideoPlayerActivity::class.java.getDeclaredField("gestureHandler").apply { isAccessible = true }
            .get(activity) as VideoControls.GestureHandler
    }

    @After
    fun tearDown() {
        Settings.VIDEO_REMEMBER_BRIGHTNESS.putValue(false)
        controllers.forEach { runCatching { it.pause().stop().destroy() } }
    }

    private fun launch(): VideoPlayerActivity {
        val film = Paths.get(temp.root.resolve("Urlaub.mp4").apply { if (!exists()) createNewFile() }.path)
        val intent = Intent(RuntimeEnvironment.getApplication(), VideoPlayerActivity::class.java)
        VideoPlayerActivity.putExtras(intent, listOf(film), 0)
        val controller = Robolectric.buildActivity(VideoPlayerActivity::class.java, intent).setup()
        controllers += controller
        val activity = controller.get()
        waitFor("the player") { activity.findViewById<PlayerView>(R.id.playerView).player != null }
        return activity
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out: $what" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            Thread.sleep(5)
        }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun hint(): String = activity.findViewById<TextView>(R.id.hint).text.toString()

    private fun root(): ViewGroup = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup

    private fun swipe(mode: VideoGestures.Mode, dx: Float, dy: Float) {
        gestures.begin(mode)
        gestures.update(mode, dx, dy)
    }

    @Test
    fun aVerticalSwipeOnTheLeftSetsTheWindowsBrightnessAndItIsRemembered() {
        Settings.VIDEO_REMEMBER_BRIGHTNESS.putValue(true)
        val height = root().height.toFloat()
        swipe(VideoGestures.Mode.BRIGHTNESS, 0f, height * 4)
        // Never 0, which turns some screens off.
        assertEquals(0.01f, activity.window.attributes.screenBrightness, 0.0001f)
        assertEquals(activity.getString(R.string.video_player_brightness_format, 0), hint())
        gestures.update(VideoGestures.Mode.BRIGHTNESS, 0f, -height * 4)
        assertEquals(1f, activity.window.attributes.screenBrightness, 0.0001f)
        assertEquals(activity.getString(R.string.video_player_brightness_format, 100), hint())
        gestures.end(VideoGestures.Mode.BRIGHTNESS, 0f, -height * 4)
        idle()

        // The next player starts as bright.
        val next = launch()
        assertEquals(1f, next.window.attributes.screenBrightness, 0.0001f)
    }

    @Test
    fun aVerticalSwipeOnTheRightSetsTheMediaVolumeFromWhereItStarted() {
        val audio = activity.getSystemService(AudioManager::class.java)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 1, 0)
        val height = root().height.toFloat()
        swipe(VideoGestures.Mode.VOLUME, 0f, -height * 4)
        assertEquals(max, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        assertEquals(activity.getString(R.string.video_player_volume_format, 100), hint())
        gestures.update(VideoGestures.Mode.VOLUME, 0f, height * 4)
        assertEquals(0, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        assertEquals(activity.getString(R.string.video_player_volume_format, 0), hint())
        gestures.end(VideoGestures.Mode.VOLUME, 0f, height * 4)
        // Back to the start: the starting volume again.
        swipe(VideoGestures.Mode.VOLUME, 0f, 0f)
        gestures.update(VideoGestures.Mode.VOLUME, 0f, -height * 4)
        gestures.update(VideoGestures.Mode.VOLUME, 0f, 0f)
        assertEquals(0, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        gestures.end(VideoGestures.Mode.VOLUME, 0f, 0f)
    }

    @Test
    fun aSidewaysSwipeShowsWhereItLandsAndJumpsOnlyOnRelease() {
        val width = root().width
        val dx = width / 2f
        val target = VideoGestures.seekTarget(0, dx, width, 0)
        assertEquals(VideoGestures.SEEK_FULL_WIDTH_MS / 2, target)
        swipe(VideoGestures.Mode.SEEK, dx, 0f)
        assertEquals(0L, player.currentPosition)
        assertTrue(hint(), hint().contains("+") && hint().endsWith("1:15"))
        gestures.end(VideoGestures.Mode.SEEK, dx, 0f)
        idle()
        assertEquals(target, player.currentPosition)

        // Back near the start: cancelled, nothing jumps.
        swipe(VideoGestures.Mode.SEEK, dx, 0f)
        gestures.end(VideoGestures.Mode.SEEK, 1f, 0f)
        idle()
        assertEquals(target, player.currentPosition)
    }

    @Test
    fun holdingPlaysTwiceAsFastAndLettingGoRestoresTheSpeed() {
        player.setPlaybackSpeed(1.25f)
        idle()
        gestures.hold(true)
        assertEquals(2f, player.playbackParameters.speed)
        gestures.hold(false)
        assertEquals(1.25f, player.playbackParameters.speed)
        // A second release changes nothing.
        gestures.hold(false)
        assertEquals(1.25f, player.playbackParameters.speed)
    }

    private fun errorMessage(error: PlaybackException): String =
        VideoPlayerActivity::class.java.getDeclaredMethod("errorMessage", PlaybackException::class.java)
            .apply { isAccessible = true }.invoke(activity, error) as String

    @Test
    fun theErrorSaysWhatWentWrong() {
        fun error(code: Int, cause: Throwable? = null) = PlaybackException("x", cause, code)
        assertEquals(
            activity.getString(R.string.video_player_error_damaged),
            errorMessage(error(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED))
        )
        assertEquals(
            activity.getString(R.string.video_player_error_read),
            errorMessage(error(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))
        )
        assertEquals(
            activity.getString(R.string.video_player_error_format),
            errorMessage(error(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        )
        assertEquals(
            activity.getString(R.string.video_player_error),
            errorMessage(error(PlaybackException.ERROR_CODE_UNSPECIFIED))
        )
        // A decoder that cannot start names the format, even behind "Unexpected runtime error".
        val hevc = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H265).build()
        val decoder = MediaCodecRenderer.DecoderInitializationException(hevc, RuntimeException(), false, 0)
        assertEquals(
            activity.getString(R.string.video_player_error_device_format, "HEVC"),
            errorMessage(error(PlaybackException.ERROR_CODE_UNSPECIFIED, RuntimeException(decoder)))
        )
        // A decoding error without a known format.
        assertEquals(
            activity.getString(R.string.video_player_error_format),
            errorMessage(error(PlaybackException.ERROR_CODE_DECODING_FAILED))
        )
    }

    private fun checkAudioTracks(tracks: Tracks) {
        VideoPlayerActivity::class.java.getDeclaredMethod("checkAudioTracks", Tracks::class.java)
            .apply { isAccessible = true }.invoke(activity, tracks)
        idle()
    }

    private fun audio(mimeType: String, id: String) =
        Format.Builder().setId(id).setSampleMimeType(mimeType).setChannelCount(2).setSampleRate(48_000).build()

    @Test
    fun anUndecodableSoundTrackGivesWayToOneThatPlays() {
        val group = TrackGroup(audio(MimeTypes.AUDIO_AC3, "ac3"), audio(MimeTypes.AUDIO_AAC, "aac"))
        checkAudioTracks(Tracks(listOf(Tracks.Group(
            group, false, intArrayOf(C.FORMAT_UNSUPPORTED_SUBTYPE, C.FORMAT_HANDLED), booleanArrayOf(true, false)
        ))))
        val override = player.trackSelectionParameters.overrides[group]!!
        assertEquals(listOf(1), override.trackIndices)
        val notice = activity.findViewById<TextView>(R.id.notice)
        assertEquals(
            activity.getString(R.string.video_player_audio_switched_format, "Dolby Digital (AC3)"),
            notice.text.toString()
        )
        assertTrue(notice.isShown)
    }

    @Test
    fun withNoPlayableSoundTrackTheScreenSaysSoOnce() {
        val group = TrackGroup(audio(MimeTypes.AUDIO_DTS, "dts"))
        val tracks = Tracks(listOf(Tracks.Group(
            group, false, intArrayOf(C.FORMAT_UNSUPPORTED_SUBTYPE), booleanArrayOf(true)
        )))
        checkAudioTracks(tracks)
        val notice = activity.findViewById<TextView>(R.id.notice)
        assertEquals(activity.getString(R.string.video_player_audio_unsupported_format, "DTS"), notice.text.toString())
        assertTrue(player.trackSelectionParameters.overrides.isEmpty())
        // Once per film.
        notice.text = ""
        checkAudioTracks(tracks)
        assertEquals("", notice.text.toString())
    }
}
