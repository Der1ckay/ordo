/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.video

import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import java.time.Duration
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.theme.night.NightModeHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
 * Touches on the video player's picture as [VideoControls] reads them: a swipe up on the right is volume, sideways a
 * seek, a double tap at the side jumps and in the middle pauses, one tap shows or hides the controls, holding plays 2×.
 */
@RunWith(RobolectricTestRunner::class)
class VideoPlayerTouchTest {
    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var controller: ActivityController<VideoPlayerActivity>
    private val activity: VideoPlayerActivity get() = controller.get()
    private lateinit var player: Player
    private lateinit var controls: VideoControls
    private lateinit var root: ViewGroup

    @Before
    fun setUp() {
        useRobolectricApplication()
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
        val film = Paths.get(temp.newFile("Urlaub.mp4").path)
        val intent = Intent(RuntimeEnvironment.getApplication(), VideoPlayerActivity::class.java)
        VideoPlayerActivity.putExtras(intent, listOf(film), 0)
        controller = Robolectric.buildActivity(VideoPlayerActivity::class.java, intent).setup()
        waitFor("the player") { activity.findViewById<PlayerView>(R.id.playerView).player != null }
        player = activity.findViewById<PlayerView>(R.id.playerView).player!!
        controls = VideoPlayerActivity::class.java.getDeclaredField("controls").apply { isAccessible = true }
            .get(activity) as VideoControls
        root = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup
        controls.gestureInsets = IntArray(4)
        // VideoPicture prepares after probing the film: until then play/pause can only mean "play".
        waitFor("the player prepared") { player.playbackState != Player.STATE_IDLE }
        idleFor(VideoControls.DOUBLE_TAP_MS * 2)
    }

    @After
    fun tearDown() {
        runCatching { controller.pause().stop().destroy() }
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out: $what" }
            idleFor(20)
            Thread.sleep(5)
        }
    }

    private fun idleFor(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private var downTime = 0L

    private fun touch(action: Int, xShare: Float, yShare: Float) {
        val now = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) downTime = now
        val event = MotionEvent.obtain(downTime, now, action, root.width * xShare, root.height * yShare, 0)
        controls.onTouch(root, event)
        event.recycle()
    }

    private fun swipe(fromX: Float, fromY: Float, toX: Float, toY: Float) {
        touch(MotionEvent.ACTION_DOWN, fromX, fromY)
        for (step in 1..4) {
            idleFor(10)
            touch(MotionEvent.ACTION_MOVE, fromX + (toX - fromX) * step / 4, fromY + (toY - fromY) * step / 4)
        }
        touch(MotionEvent.ACTION_UP, toX, toY)
        idleFor(10)
    }

    private fun tap(xShare: Float) {
        touch(MotionEvent.ACTION_DOWN, xShare, 0.5f)
        idleFor(30)
        touch(MotionEvent.ACTION_UP, xShare, 0.5f)
        idleFor(60)
    }

    @Test
    fun aSwipeUpOnTheRightRaisesTheVolume() {
        val audio = activity.getSystemService(AudioManager::class.java)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 1, 0)
        swipe(0.8f, 0.8f, 0.8f, 0.1f)
        assertTrue(audio.getStreamVolume(AudioManager.STREAM_MUSIC) > 1)
    }

    @Test
    fun aSidewaysSwipeSeeksOnRelease() {
        swipe(0.3f, 0.5f, 0.8f, 0.5f)
        // Half the width is half of the full-width seek; the slop before the swipe counts as a few pixels.
        assertEquals((VideoGestures.SEEK_FULL_WIDTH_MS / 2).toDouble(), player.currentPosition.toDouble(), 3_000.0)
    }

    @Test
    fun aDoubleTapAtTheSideJumpsAndInTheMiddlePauses() {
        tap(0.9f)
        tap(0.9f)
        idleFor(VideoControls.DOUBLE_TAP_MS * 2)
        assertEquals(VideoControls.SEEK_STEP_S * 1_000L, player.currentPosition)

        val playing = player.playWhenReady
        tap(0.5f)
        tap(0.5f)
        idleFor(VideoControls.DOUBLE_TAP_MS * 2)
        assertNotEquals(playing, player.playWhenReady)
    }

    @Test
    fun oneTapShowsOrHidesTheControls() {
        val before = controls.isShown
        tap(0.5f)
        idleFor(VideoControls.DOUBLE_TAP_MS * 2)
        assertEquals(!before, controls.isShown)
        tap(0.5f)
        idleFor(VideoControls.DOUBLE_TAP_MS * 2)
        assertEquals(before, controls.isShown)
    }

    @Test
    fun holdingPlaysTwiceAsFastUntilTheFingerLifts() {
        touch(MotionEvent.ACTION_DOWN, 0.5f, 0.5f)
        idleFor(VideoControls.HOLD_MS + 50)
        assertEquals(2f, player.playbackParameters.speed)
        touch(MotionEvent.ACTION_UP, 0.5f, 0.5f)
        idleFor(10)
        assertEquals(1f, player.playbackParameters.speed)
        // The hold was no tap: the controls did not toggle.
        val shown = controls.isShown
        idleFor(VideoControls.DOUBLE_TAP_MS * 2)
        assertEquals(shown, controls.isShown)
    }

    @Test
    fun whileLockedATapOnlyShowsTheUnlockButtonAndHoldingItUnlocks() {
        controls.setLocked(true)
        idleFor(10)
        val unlock = activity.findViewById<View>(R.id.unlock)
        tap(0.5f)
        assertTrue(unlock.isShown)
        assertEquals(false, controls.isShown)
        val down = MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), MotionEvent.ACTION_DOWN, 1f, 1f, 0)
        unlock.dispatchTouchEvent(down)
        idleFor(VideoControls.UNLOCK_HOLD_MS + 50)
        assertEquals(false, controls.isLocked)
        assertTrue(controls.isShown)
    }
}
