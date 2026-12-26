/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.video.background

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.ui.PlayerView
import com.google.common.util.concurrent.ListenableFuture
import java.time.Duration
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.theme.night.NightModeHelper
import me.zhanghai.android.files.util.valueCompat
import me.zhanghai.android.files.viewer.video.VideoPlayerActivity
import me.zhanghai.android.files.viewer.video.VideoRepeatMode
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

/**
 * The video player's session from the outside: Ordo's own [VideoActions] over a real MediaController (sleep timer,
 * repeat, subtitles off, the state), and the picture-in-picture window's buttons, which reach the player as broadcasts.
 */
@RunWith(RobolectricTestRunner::class)
class VideoBackgroundSessionTest {
    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var controller: ActivityController<VideoPlayerActivity>
    private val activity: VideoPlayerActivity get() = controller.get()
    private lateinit var player: Player
    private lateinit var background: VideoBackgroundController
    private var mediaController: MediaController? = null
    private lateinit var end: String

    @Before
    fun setUp() {
        useRobolectricApplication()
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
        shadowOf(RuntimeEnvironment.getApplication().packageManager)
            .setSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE, true)
        end = Settings.VIDEO_END.valueCompat
        val film = Paths.get(temp.newFile("Urlaub.mp4").path)
        val intent = Intent(RuntimeEnvironment.getApplication(), VideoPlayerActivity::class.java)
        VideoPlayerActivity.putExtras(intent, listOf(film), 0)
        controller = Robolectric.buildActivity(VideoPlayerActivity::class.java, intent).setup()
        waitFor("the player") { activity.findViewById<PlayerView>(R.id.playerView).player != null }
        player = activity.findViewById<PlayerView>(R.id.playerView).player!!
        background = VideoPlayerActivity::class.java.getDeclaredField("background").apply { isAccessible = true }
            .get(activity) as VideoBackgroundController
    }

    @After
    fun tearDown() {
        mediaController?.release()
        Settings.VIDEO_END.putValue(end)
        runCatching { controller.pause().stop().destroy() }
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out: $what" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            Thread.sleep(5)
        }
    }

    private fun <T> ListenableFuture<T>.await(): T {
        waitFor("the answer") { isDone }
        return get()
    }

    private fun actions(): VideoActions {
        val session = VideoBackground.session!!
        val built = MediaController.Builder(activity, session.token).buildAsync().await()
        mediaController = built
        return VideoBackground.actions(activity, built)
    }

    @Test
    fun ordosOwnControllerSetsTheSleepTimerKeepsRepeatOneAndReadsTheState() {
        val actions = actions()
        actions.setSleepTimer(30)
        waitFor("the sleep timer") { background.sleepTimer.isActive }
        assertEquals(30, background.sleepTimer.minutes)

        // Repeat-one is fixed by the player design; controller commands cannot turn looping off.
        actions.setRepeat(VideoRepeatMode.NEXT)
        waitFor("repeat one remains enabled") { Settings.VIDEO_END.valueCompat == VideoRepeatMode.ONE.name }
        actions.cycleRepeat()
        waitFor("repeat one remains enabled after cycling") {
            Settings.VIDEO_END.valueCompat == VideoRepeatMode.ONE.name
        }

        val state = actions.state().await()!!
        assertEquals(player.currentMediaItem!!.mediaId, state.mediaId)
        assertEquals(VideoRepeatMode.ONE, state.repeat)
        assertTrue(state.sleepRemainingMs > 0)
        assertFalse(state.sleepEndOfVideo)
        assertEquals(1f, state.speed)

        actions.setSleepTimer(0, endOfVideo = true)
        waitFor("the end of the video") { background.sleepTimer.endOfVideo }
        assertTrue(actions.state().await()!!.sleepEndOfVideo)
    }

    @Test
    fun subtitlesOffByCommandSwitchTheTextTracksOff() {
        val actions = actions()
        assertFalse(C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes)
        actions.setSubtitleLanguage(null)
        waitFor("text off") { C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes }
        // A language the film does not have changes nothing.
        val before = player.trackSelectionParameters
        actions.setAudioLanguage("ja")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        assertEquals(before, player.trackSelectionParameters)
    }

    @Test
    fun thePictureInPictureButtonsJumpAndPlay() {
        assertTrue(VideoPlayerActivity::class.java.getDeclaredMethod("getMoreMenu").apply { isAccessible = true }
            .invoke(activity).let { it as android.view.Menu }.findItem(R.id.actionPip).isVisible)
        fun press(control: Int) {
            activity.sendBroadcast(
                Intent("me.zhanghai.android.files.video.PIP_CONTROL").setPackage(activity.packageName)
                    .putExtra("control", control)
            )
            shadowOf(Looper.getMainLooper()).idle()
        }
        press(3)
        assertEquals(10_000L, player.currentPosition)
        press(3)
        assertEquals(20_000L, player.currentPosition)
        press(1)
        assertEquals(10_000L, player.currentPosition)
        press(1)
        press(1)
        assertEquals(0L, player.currentPosition)
        player.pause()
        press(2)
        assertTrue(player.playWhenReady)
    }
}
