/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.video

import android.content.DialogInterface
import android.content.Intent
import android.os.Looper
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import java.io.File
import java.net.URI
import java.time.Duration
import java8.nio.file.Path
import java8.nio.file.Paths
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.R
import me.zhanghai.android.files.filejob.NioTestFileSystem
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.theme.night.NightModeHelper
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
import org.robolectric.shadows.ShadowDialog

/**
 * The video player on real files ([NioTestFileSystem]; the Linux provider is native): "Continue watching" going to
 * the saved place, "Video info" with the file's size and folder, and "Delete", after which the next film plays
 * or the player closes.
 */
@RunWith(RobolectricTestRunner::class)
class VideoPlayerFileTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val controllers = mutableListOf<ActivityController<VideoPlayerActivity>>()
    private val locale = java.util.Locale.getDefault()

    @Before
    fun setUp() {
        useRobolectricApplication()
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
        if (FileSystemProvider.installedProviders().none { it.scheme == SCHEME }) {
            FileSystemProvider.installProvider(NioTestFileSystem().provider())
        }
    }

    @After
    fun tearDown() {
        controllers.forEach { runCatching { it.pause().stop().destroy() } }
        java.util.Locale.setDefault(locale)
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out: $what" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            Thread.sleep(5)
        }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))

    private fun film(name: String): File = File(temp.root, name).apply { writeBytes(ByteArray(1_000)) }

    private fun nio(file: File): Path = Paths.get(URI.create("$SCHEME://${file.absolutePath}"))

    private fun launch(vararg films: File, resume: Boolean = false): VideoPlayerActivity {
        val intent = Intent(RuntimeEnvironment.getApplication(), VideoPlayerActivity::class.java)
        VideoPlayerActivity.putExtras(intent, films.map(::nio), 0, resume)
        val controller = Robolectric.buildActivity(VideoPlayerActivity::class.java, intent).setup()
        controllers += controller
        val activity = controller.get()
        waitFor("the player") { activity.player() != null }
        return activity
    }

    private fun VideoPlayerActivity.player(): Player? = findViewById<PlayerView>(R.id.playerView).player

    private fun VideoPlayerActivity.moreMenu(): Menu =
        VideoPlayerActivity::class.java.getDeclaredMethod("getMoreMenu").apply { isAccessible = true }
            .invoke(this) as Menu

    private fun remember(file: File, positionMs: Long) {
        val key = VideoResumeStore.key(nio(file).toUri().toString(), file.length(), file.lastModified())
        VideoResumeStore(RuntimeEnvironment.getApplication()).write(key, positionMs, 120_000)
    }

    @Test
    fun continueWatchingGoesToTheSavedPlaceAtOnce() {
        val urlaub = film("Urlaub.mp4")
        remember(urlaub, 45_000)
        val activity = launch(urlaub, resume = true)
        waitFor("the saved place") { activity.player()!!.currentPosition == 45_000L }
        assertFalse(activity.findViewById<View>(R.id.resumePill).isShown)
    }

    @Test
    fun videoInfoNamesTheFilesFolder() {
        val activity = launch(film("Urlaub.mp4"))
        activity.moreMenu().performIdentifierAction(R.id.actionFileInfo, 0)
        waitFor("the info sheet") { ShadowDialog.getLatestDialog()?.isShowing == true }
        val texts = mutableListOf<String>()
        fun walk(view: View) {
            if (view is TextView && view.isShown) texts += view.text.toString()
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(ShadowDialog.getLatestDialog().window!!.decorView)
        assertTrue(texts.toString(), texts.any { it == temp.root.absolutePath })
    }

    private fun delete(activity: VideoPlayerActivity) {
        activity.moreMenu().performIdentifierAction(R.id.actionDelete, 0)
        idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
    }

    @Test
    fun deletingAFilmPlaysTheNextOneAndTheLastClosesThePlayer() {
        val first = film("a.mp4")
        val second = film("b.mp4")
        val activity = launch(first, second)
        val player = activity.player()!!
        delete(activity)
        waitFor("the file gone") { !first.exists() }
        waitFor("the next film") { player.mediaItemCount == 1 }
        assertEquals(nio(second).toUri().toString(), player.currentMediaItem!!.mediaId)
        assertTrue(player.playWhenReady)

        delete(activity)
        waitFor("the last file gone") { !second.exists() }
        waitFor("the player closed") { activity.isFinishing }
    }

    @Test
    fun cancellingTheDeleteKeepsTheFilm() {
        val urlaub = film("Urlaub.mp4")
        val activity = launch(urlaub)
        activity.moreMenu().performIdentifierAction(R.id.actionDelete, 0)
        idle()
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        idle()
        assertTrue(urlaub.exists())
        // The question paused the film.
        assertFalse(activity.player()!!.playWhenReady)
    }

    private fun sheetView(text: String): View {
        fun find(view: View): View? = when {
            view is TextView && view.text.toString() == text -> view
            view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
            else -> null
        }
        var view = find(ShadowDialog.getLatestDialog().window!!.decorView) ?: error("\"$text\" not in the sheet")
        while (!view.isClickable) view = view.parent as View
        return view
    }

    @Test
    fun theSubtitleSheetChoosesAFileStepsTheDelayAndOpensThePicker() {
        val urlaub = film("Urlaub.mp4")
        File(temp.root, "Urlaub.de.srt").writeText("1\n00:00:00,000 --> 00:00:05,000\nHallo\n")
        java.util.Locale.setDefault(java.util.Locale.US)
        val activity = launch(urlaub)
        val subtitles = VideoPlayerActivity::class.java.getDeclaredField("subtitles").apply { isAccessible = true }
            .get(activity) as me.zhanghai.android.files.viewer.video.subtitles.VideoSubtitles
        waitFor("the subtitle file found") { subtitles.choices().size == 2 }
        activity.moreMenu().performIdentifierAction(R.id.actionSubtitles, 0)
        idle()
        sheetView("German · Urlaub.de.srt").performClick()
        waitFor("the file on screen") { subtitles.activeFile != null }

        // The delay's steps, in the device's number format.
        sheetView("+1 s").performClick()
        idle()
        assertEquals(1_000L, subtitles.delayMs)
        sheetView("−0.1 s").performClick()
        idle()
        assertEquals(900L, subtitles.delayMs)

        sheetView(activity.getString(R.string.video_subtitles_load)).performClick()
        idle()
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, shadowOf(activity).nextStartedActivityForResult.intent.action)
    }

    companion object {
        private const val SCHEME = "nio-test"
    }
}
