/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.video

import android.content.Intent
import android.os.Looper
import android.view.KeyEvent
import android.view.Menu
import android.view.View
import android.view.WindowManager
import androidx.appcompat.widget.Toolbar
import androidx.fragment.app.FragmentActivity
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.theme.night.NightModeHelper
import me.zhanghai.android.files.util.valueCompat
import me.zhanghai.android.files.viewer.video.vault.VaultVideos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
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
import org.robolectric.shadows.ShadowDialog

/** The video player screen on its real ExoPlayer: the start, its controls, the More entries, keys and a recreate. */
@RunWith(RobolectricTestRunner::class)
class VideoPlayerScreenTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val controllers = mutableListOf<ActivityController<VideoPlayerActivity>>()

    @Before
    fun setUp() {
        useRobolectricApplication()
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
    }

    @org.junit.After
    fun tearDown() {
        controllers.forEach { runCatching { it.pause().stop().destroy() } }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** Idles the main thread until [condition] holds: the stores load and the player works on threads of their own. */
    private fun waitFor(what: String, condition: () -> Boolean) =
        check(eventually(condition)) { "timed out waiting for $what\n${busyWorkers()}" }

    // CI only (full suite in one JVM, 17.12.2026): the player sometimes never came. Shows what holds the coroutine workers.
    private fun busyWorkers() = Thread.getAllStackTraces().filterKeys { it.name.startsWith("DefaultDispatcher") }
        .map { (thread, stack) -> "${thread.name} ${thread.state}: ${stack.take(6).joinToString(" < ")}" }
        .joinToString("\n")

    // The clock moves with the main looper: the player's thread waits on it.
    private fun eventually(condition: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + 20_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20))
            if (condition()) return true
            if (System.currentTimeMillis() > end) return false
            Thread.sleep(5)
        }
    }

    private fun intent() = Intent(RuntimeEnvironment.getApplication(), VideoPlayerActivity::class.java)

    private fun launch(intent: Intent): VideoPlayerActivity {
        val controller = Robolectric.buildActivity(VideoPlayerActivity::class.java, intent).setup()
        controllers += controller
        val activity = controller.get()
        waitFor("the player") { activity.player() != null }
        return activity
    }

    private fun launchFilms(vararg names: String, start: Int = 0): VideoPlayerActivity {
        val paths = names.map { Paths.get(temp.newFile(it).path) }
        return launch(intent().also { VideoPlayerActivity.putExtras(it, paths, start) })
    }

    private fun VideoPlayerActivity.player(): Player? = findViewById<PlayerView>(R.id.playerView).player

    private fun VideoPlayerActivity.moreMenu(): Menu =
        VideoPlayerActivity::class.java.getDeclaredMethod("getMoreMenu").apply { isAccessible = true }
            .invoke(this) as Menu

    private fun VideoPlayerActivity.click(id: Int) {
        findViewById<View>(id).performClick()
        idle()
    }

    private fun VideoPlayerActivity.key(code: Int) {
        dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        idle()
    }

    @Test
    fun theTokenHandsOverTheWholeFolderFromTheChosenFilm() {
        val activity = launchFilms("a.mp4", "b.mp4", "c.mp4", start = 1)
        val player = activity.player()!!
        assertEquals(3, player.mediaItemCount)
        assertEquals(1, player.currentMediaItemIndex)
        activity.click(R.id.next)
        assertEquals(2, player.currentMediaItemIndex)
        activity.click(R.id.previous)
        activity.click(R.id.previous)
        assertEquals(0, player.currentMediaItemIndex)
    }

    @Test
    fun aForeignStartWithoutContentCloses() {
        val controller = Robolectric.buildActivity(VideoPlayerActivity::class.java, intent()).create()
        assertTrue(controller.get().isFinishing)
    }

    @Test
    fun aForeignUriIsRefused() {
        // From another app only a content:// URI it grants may open a film: a file:// path or an ungranted URI not.
        val film = temp.newFile("x.mp4")
        for (data in listOf(
            android.net.Uri.fromFile(film), android.net.Uri.parse("content://other.app/film.mp4"),
            android.net.Uri.parse("content://user@other.app/film.mp4")
        )) {
            val intent = intent().setData(data)
            if (data.scheme == "content" && data.userInfo != null) intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val controller = Robolectric.buildActivity(VideoPlayerActivity::class.java, intent).create()
            assertTrue(data.toString(), controller.get().isFinishing)
        }
    }

    @Test
    fun aVaultFilmStaysOutOfScreenshotsAndNeverLeavesOrdo() {
        val activity = launch(intent().also { VideoPlayerActivity.putVaultExtras(it, listOf(VaultVideos.uri("v1")), 0) })
        assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        assertFalse(activity.findViewById<Toolbar>(R.id.toolbar).menu.findItem(R.id.actionCast).isVisible)
        assertFalse(activity.moreMenu().findItem(R.id.actionOpenWith).isVisible)
        // Its name never shows: the item has the neutral title.
        assertEquals(
            activity.getString(R.string.video_library_vault_title),
            activity.player()!!.currentMediaItem!!.mediaMetadata.title.toString()
        )
        // Without its screen a vault film does not go on.
        controllers.single().pause().stop()
        assertTrue(activity.isFinishing)
    }

    @Test
    fun theResizeButtonCyclesThePictureFormat() {
        val activity = launchFilms("a.mp4")
        val view = activity.findViewById<PlayerView>(R.id.playerView)
        assertEquals(AspectRatioFrameLayout.RESIZE_MODE_FIT, view.resizeMode)
        activity.click(R.id.resize)
        assertEquals(AspectRatioFrameLayout.RESIZE_MODE_ZOOM, view.resizeMode)
        activity.click(R.id.resize)
        assertEquals(AspectRatioFrameLayout.RESIZE_MODE_FILL, view.resizeMode)
        activity.click(R.id.resize)
        assertEquals(AspectRatioFrameLayout.RESIZE_MODE_FIT, view.resizeMode)
    }

    @Test
    fun theRepeatButtonCyclesAndIsRemembered() {
        val activity = launchFilms("a.mp4", "b.mp4")
        val seen = mutableListOf(Settings.VIDEO_END.valueCompat)
        repeat(VideoRepeatMode.entries.size) {
            activity.click(R.id.repeat)
            seen += Settings.VIDEO_END.valueCompat
        }
        assertEquals(VideoRepeatMode.entries.map { it.name }.toSet(), seen.drop(1).toSet())
        // Three presses go round once.
        assertEquals(seen.first(), seen.last())
    }

    @Test
    fun keysPlayPauseAndToggleTheControls() {
        val activity = launchFilms("a.mp4")
        val player = activity.player()!!
        assertTrue(player.playWhenReady)
        activity.key(KeyEvent.KEYCODE_SPACE)
        assertFalse(player.playWhenReady)
        activity.key(KeyEvent.KEYCODE_K)
        assertTrue(player.playWhenReady)
        // Seeking, volume, mute, frame steps and the controls key are all taken by the player.
        for (code in listOf(
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_J, KeyEvent.KEYCODE_L,
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_M, KeyEvent.KEYCODE_F,
            KeyEvent.KEYCODE_PERIOD, KeyEvent.KEYCODE_COMMA
        )) {
            assertTrue("key $code", activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)))
            activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
            idle()
        }
    }

    @Test
    fun theLockTakesTheKeysAway() {
        val activity = launchFilms("a.mp4")
        activity.click(R.id.lock)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.unlock).visibility)
        val player = activity.player()!!
        val playing = player.playWhenReady
        activity.key(KeyEvent.KEYCODE_SPACE)
        assertEquals(playing, player.playWhenReady)
    }

    @Test
    fun theCentreButtonsPlayAndJump() {
        val activity = launchFilms("a.mp4")
        val player = activity.player()!!
        // VideoPicture prepares after probing the film (up to 400 ms): an idle player's button can only mean "play".
        waitFor("the player prepared") { player.playbackState != Player.STATE_IDLE }
        activity.click(R.id.playPause)
        assertFalse(player.playWhenReady)
        activity.click(R.id.playPause)
        assertTrue(player.playWhenReady)
        activity.click(R.id.forward)
        activity.click(R.id.rewind)
        activity.click(R.id.elapsed)
        assertTrue(player.currentPosition >= 0L)
    }

    private fun opensSomething(activity: FragmentActivity, action: () -> Unit): Boolean {
        val fragments = activity.supportFragmentManager.fragments.size
        val dialog = ShadowDialog.getLatestDialog()
        action()
        // Some sheets read the file first, off the main thread.
        return eventually {
            val newDialog = ShadowDialog.getLatestDialog()
            activity.supportFragmentManager.fragments.size > fragments ||
                (newDialog != null && newDialog !== dialog && newDialog.isShowing)
        }
    }

    @Test
    fun everyMoreEntryOpensItsSheet() {
        val activity = launchFilms("a.mp4")
        val menu = activity.moreMenu()
        for (id in listOf(
            R.id.actionSound, R.id.actionAudioTrack, R.id.actionSubtitles, R.id.actionPictureAdjust,
            // File info reads the file's attributes through native code first: not on the JVM.
            R.id.actionSpeed, R.id.actionSleepTimer
        )) {
            assertTrue(activity.resources.getResourceEntryName(id), opensSomething(activity) {
                menu.performIdentifierAction(id, 0)
            })
            // Each sheet closes again before the next one.
            activity.supportFragmentManager.fragments.forEach {
                (it as? androidx.fragment.app.DialogFragment)?.dismissAllowingStateLoss()
            }
            ShadowDialog.getLatestDialog()?.dismiss()
            idle()
        }
        val toolbar = activity.findViewById<Toolbar>(R.id.toolbar)
        assertTrue(opensSomething(activity) { toolbar.menu.performIdentifierAction(R.id.actionMore, 0) })
    }

    @Test
    fun pictureEnhanceTogglesItsCheck() {
        val activity = launchFilms("a.mp4")
        val item = activity.moreMenu().findItem(R.id.actionPictureEnhance)
        val before = item.isChecked
        activity.moreMenu().performIdentifierAction(R.id.actionPictureEnhance, 0)
        idle()
        assertEquals(!before, item.isChecked)
        activity.moreMenu().performIdentifierAction(R.id.actionPictureEnhance, 0)
        idle()
        assertEquals(before, item.isChecked)
    }

    @Test
    fun aRecreatedScreenKeepsTheFilmAndItsFormat() {
        val activity = launchFilms("a.mp4", "b.mp4", start = 1)
        activity.click(R.id.resize)
        val controller = controllers.single()
        controller.recreate()
        val recreated = controller.get()
        waitFor("the new player") { recreated.player() != null }
        assertNotEquals(activity, recreated)
        assertEquals(1, recreated.player()!!.currentMediaItemIndex)
        assertEquals(
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM, recreated.findViewById<PlayerView>(R.id.playerView).resizeMode
        )
    }

    @Test
    fun pictureInPictureHidesThePreviewAndBackComes() {
        val activity = launchFilms("a.mp4")
        activity.onPictureInPictureModeChanged(true, activity.resources.configuration)
        activity.onPictureInPictureModeChanged(false, activity.resources.configuration)
        activity.onMultiWindowModeChanged(true, activity.resources.configuration)
        idle()
        assertNotNull(activity.player())
    }

    /** Taps the entry with [text] in the sheet on top. */
    private fun clickInSheet(text: String) {
        val root = ShadowDialog.getLatestDialog()!!.window!!.decorView
        fun find(view: View): View? = when {
            view is android.widget.TextView && view.text.toString() == text -> view
            view is android.view.ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
            else -> null
        }
        var view = checkNotNull(find(root)) { "no \"$text\" in the sheet" }
        while (!view.isClickable) view = view.parent as View
        view.performClick()
        idle()
    }

    private fun sheetTexts(): List<String> {
        val texts = mutableListOf<String>()
        fun collect(view: View) {
            if (view is android.widget.TextView) texts += view.text.toString()
            if (view is android.view.ViewGroup) (0 until view.childCount).forEach { collect(view.getChildAt(it)) }
        }
        collect(ShadowDialog.getLatestDialog()!!.window!!.decorView)
        return texts
    }

    @Test
    fun theSpeedSheetSetsTheSpeedAndARecreateKeepsIt() {
        val activity = launchFilms("a.mp4")
        activity.click(R.id.speed)
        clickInSheet(activity.getString(R.string.video_player_speed_format, java.text.NumberFormat.getInstance().format(1.5)))
        assertEquals(1.5f, activity.player()!!.playbackParameters.speed)
        controllers.single().recreate()
        val recreated = controllers.single().get()
        waitFor("the new player") { recreated.player() != null }
        assertEquals(1.5f, recreated.player()!!.playbackParameters.speed)
    }

    @Test
    fun theSleepTimerCanStopAtTheEndOfTheFilmAndOutlivesARecreate() {
        val activity = launchFilms("a.mp4")
        activity.moreMenu().performIdentifierAction(R.id.actionSleepTimer, 0)
        idle()
        clickInSheet(activity.getString(R.string.video_sleep_end_of_video))
        controllers.single().recreate()
        val recreated = controllers.single().get()
        waitFor("the new player") { recreated.player() != null }
        recreated.moreMenu().performIdentifierAction(R.id.actionSleepTimer, 0)
        idle()
        assertTrue(recreated.getString(R.string.video_sleep_remaining_end) in sheetTexts())
        // Off again.
        clickInSheet(recreated.getString(R.string.video_sleep_off))
        recreated.moreMenu().performIdentifierAction(R.id.actionSleepTimer, 0)
        idle()
        assertFalse(recreated.getString(R.string.video_sleep_remaining_end) in sheetTexts())
    }

    @Test
    fun theSubtitleSheetStoresItsStyle() {
        val activity = launchFilms("a.mp4")
        activity.findViewById<Toolbar>(R.id.toolbar).menu.performIdentifierAction(R.id.actionSubtitles, 0)
        idle()
        val colors = activity.resources.getStringArray(R.array.video_subtitles_color_names)
        val fonts = activity.resources.getStringArray(R.array.video_subtitles_font_names)
        clickInSheet(colors[1])
        clickInSheet(fonts[1])
        val style = kotlinx.coroutines.runBlocking {
            me.zhanghai.android.files.viewer.video.subtitles.SubtitleStore.load(activity).style
        }
        assertEquals(me.zhanghai.android.files.viewer.video.subtitles.SubtitleStyle.Color.values()[1], style.color)
        assertEquals(me.zhanghai.android.files.viewer.video.subtitles.SubtitleStyle.Font.values()[1], style.font)
    }
}
