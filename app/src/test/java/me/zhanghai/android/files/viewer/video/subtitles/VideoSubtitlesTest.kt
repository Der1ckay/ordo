/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.video.subtitles

import android.content.Context
import android.os.Looper
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.text.Cue
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import java.io.File
import java.io.RandomAccessFile
import java.net.URI
import java.time.Duration
import java.util.Locale
import java8.nio.file.Paths
import java8.nio.file.spi.FileSystemProvider
import kotlinx.coroutines.runBlocking
import me.zhanghai.android.files.R
import me.zhanghai.android.files.filejob.NioTestFileSystem
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowToast

/**
 * Subtitle files on the player's real ExoPlayer and PlayerView: found next to the film, read with their charset,
 * drawn on the player's clock with the delay, cleaned of sound descriptions, slowed down for fast text, and refused
 * with a message when they cannot be read. The films are files of [NioTestFileSystem] (the Linux provider is native).
 */
@RunWith(RobolectricTestRunner::class)
class VideoSubtitlesTest {
    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var controller: ActivityController<AppCompatActivity>
    private val activity: AppCompatActivity get() = controller.get()
    private lateinit var player: ExoPlayer
    private lateinit var playerView: PlayerView
    private lateinit var store: SubtitleStore
    private lateinit var subtitles: VideoSubtitles
    private val lead = SubtitleLead()
    private var locale: Locale = Locale.getDefault()
    private lateinit var folder: File

    @Before
    fun setUp() {
        useRobolectricApplication()
        if (FileSystemProvider.installedProviders().none { it.scheme == SCHEME }) {
            FileSystemProvider.installProvider(NioTestFileSystem().provider())
        }
        Locale.setDefault(Locale.US)
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        activity.setTheme(R.style.Theme_MaterialFiles)
        controller.setup()
        playerView = PlayerView(activity)
        val bottomBar = View(activity)
        activity.setContentView(FrameLayout(activity).apply {
            addView(playerView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(bottomBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 120, Gravity.BOTTOM))
        })
        player = ExoPlayer.Builder(activity).build()
        playerView.player = player
        store = runBlocking {
            SubtitleStore.load { activity.getSharedPreferences("video_subtitles_test", Context.MODE_PRIVATE) }
        }
        subtitles = VideoSubtitles(activity, player, playerView, bottomBar, lead, store)
        folder = temp.newFolder("Filme")
        idle()
    }

    @After
    fun tearDown() {
        Locale.setDefault(locale)
        // The settings are process-wide objects: back to their defaults for the next test.
        Settings.VIDEO_SUBTITLE_SOUNDS.putValue(true)
        Settings.VIDEO_SUBTITLE_SLOW_DOWN.putValue(false)
        subtitles.release()
        player.release()
        controller.pause().stop().destroy()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out: $what" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            Thread.sleep(5)
        }
    }

    private fun uri(file: File): String = Paths.get(URI.create("$SCHEME://${file.absolutePath}")).toUri().toString()

    private fun file(name: String, text: String, charset: java.nio.charset.Charset = Charsets.UTF_8): File =
        File(folder, name).apply { writeBytes(text.toByteArray(charset)) }

    /** Starts the film [name] in [folder]; its subtitle files are looked for on a worker thread. */
    private fun play(name: String = "Urlaub.mp4", expectedFiles: Int = 0): String {
        val film = File(folder, name).apply { writeBytes(ByteArray(16)) }
        val id = uri(film)
        player.setMediaItem(MediaItem.Builder().setMediaId(id).setUri(id).build())
        waitFor("$expectedFiles subtitle files") { subtitles.choices().size == expectedFiles + 1 }
        return id
    }

    private fun fileChoice(index: Int = 0) = subtitles.choices().drop(1)[index].choice as SubtitleChoice.File

    private fun load(choice: SubtitleChoice.File) {
        subtitles.choose(choice)
        waitFor("the file on screen") { subtitles.activeFile?.uri == choice.uri }
    }

    @Suppress("UNCHECKED_CAST")
    private fun shownCues(): List<Cue> =
        SubtitleView::class.java.getDeclaredField("cues").apply { isAccessible = true }
            .get(playerView.subtitleView) as List<Cue>

    private fun shownText(): String = shownCues().joinToString("\n") { it.text.toString() }

    @Test
    fun aFileNextToTheFilmIsFoundReadAndDrawnWithItsSpeakerColour() {
        file("Urlaub.de.srt", "1\n00:00:00,000 --> 00:00:05,000\n[Musik]\nANNA: Hallo Welt\n")
        file("Urlaubsfotos.srt", "1\n00:00:00,000 --> 00:00:05,000\nNicht für diesen Film\n")
        val id = play(expectedFiles = 1)
        val candidate = subtitles.choices()[1]
        assertEquals("de", candidate.language)
        assertEquals(listOf(listOf("German", "Urlaub.de.srt")), subtitles.infoRows())
        val choice = candidate.choice as SubtitleChoice.File
        assertEquals("Urlaub.de.srt", subtitles.file(choice)?.fileName)

        load(choice)
        assertEquals("UTF-8", subtitles.usedCharset)
        assertEquals(choice, subtitles.currentChoice())
        assertEquals("[Musik]\nANNA: Hallo Welt", shownText())
        val text = shownCues().single().text as Spanned
        val colour = text.getSpans(0, text.length, ForegroundColorSpan::class.java).single()
        assertEquals("ANNA:", text.subSequence(text.getSpanStart(colour), text.getSpanEnd(colour)).toString())
        // Chosen by the viewer: remembered for this film.
        assertEquals(choice, store.read(id)?.choice)
    }

    @Test
    fun soundDescriptionsGoWhenTheSettingSaysSo() {
        Settings.VIDEO_SUBTITLE_SOUNDS.putValue(false)
        file("Urlaub.srt", "1\n00:00:00,000 --> 00:00:05,000\n[Musik]\nANNA: Hallo Welt\n\n" +
            "2\n00:00:06,000 --> 00:00:08,000\n[Applaus]\n")
        play(expectedFiles = 1)
        load(fileChoice())
        assertEquals("ANNA: Hallo Welt", shownText())
    }

    @Test
    fun theDelayShiftsTheLinesAndIsRememberedWithinItsBounds() {
        file("Urlaub.srt", "1\n00:00:00,000 --> 00:00:05,000\nHallo\n")
        val id = play(expectedFiles = 1)
        load(fileChoice())
        assertEquals("Hallo", shownText())

        // Two seconds later: at the film's start the line has not come yet.
        subtitles.changeDelay(2_000)
        assertEquals(2_000, subtitles.delayMs)
        assertEquals(emptyList<Cue>(), shownCues())
        assertEquals(2_000L, store.read(id)?.delayMs)
        // A file runs early without asking the renderer ahead: that is only for tracks inside the film.
        assertEquals(0L, lead.leadUs)

        subtitles.changeDelay(-2_000)
        assertEquals(0, subtitles.delayMs)
        assertEquals("Hallo", shownText())
        subtitles.changeDelay(-2_000_000)
        assertEquals(-SubtitleTimeline.MAX_DELAY_MS, subtitles.delayMs)
    }

    @Test
    fun aManualCharsetHoldsForItsFileUntilItIsDetectedAgain() {
        file("Urlaub.de.srt", "1\n00:00:00,000 --> 00:00:05,000\nGrüße\n", Charsets.ISO_8859_1)
        val id = play(expectedFiles = 1)
        load(fileChoice())
        assertEquals("windows-1252", subtitles.usedCharset)
        assertEquals("Grüße", shownText())
        assertNull(subtitles.charsetOverride)

        subtitles.changeCharset("windows-1251")
        waitFor("the file read again") { subtitles.usedCharset == "windows-1251" }
        assertEquals("windows-1251", subtitles.charsetOverride)
        assertEquals("windows-1251", store.read(id)?.charset)
        assertEquals("GrьЯe", shownText())

        subtitles.changeCharset(null)
        waitFor("the charset detected again") { subtitles.usedCharset == "windows-1252" }
        assertNull(subtitles.charsetOverride)
        assertEquals("Grüße", shownText())
    }

    @Test
    fun aUnicodeFileForgetsAManualCharset() {
        file("Urlaub.srt", "1\n00:00:00,000 --> 00:00:05,000\nfür\n")
        val id = play(expectedFiles = 1)
        load(fileChoice())
        subtitles.changeCharset("windows-1252")
        waitFor("the file read again") { store.read(id)?.charset == null && subtitles.usedCharset == "UTF-8" }
        idle()
        // The sheet shows "Automatic (UTF-8)" again, and the text stays right.
        assertNull(subtitles.charsetOverride)
        assertNull(store.read(id)?.charset)
        assertEquals("für", shownText())
    }

    @Test
    fun aFileThatCannotBeReadIsNotKeptAndSaysSo() {
        val sidecar = file("Urlaub.srt", "1\n00:00:00,000 --> 00:00:05,000\nHallo\n")
        val id = play(expectedFiles = 1)
        val choice = fileChoice()
        sidecar.delete()
        subtitles.choose(choice)
        waitFor("the message") { ShadowToast.getTextOfLatestToast() != null }
        assertEquals(activity.getString(R.string.video_subtitles_read_error), ShadowToast.getTextOfLatestToast())
        assertNull(subtitles.activeFile)
        assertNull(store.read(id)?.choice)
        // The film's own tracks are allowed again.
        assertFalse(C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes)
    }

    @Test
    fun aGiantFileIsRefusedBeforeItIsRead() {
        val sidecar = File(folder, "Urlaub.srt")
        RandomAccessFile(sidecar, "rw").use { it.setLength(SubtitleFiles.MAX_BYTES + 1L) }
        play(expectedFiles = 1)
        subtitles.choose(fileChoice())
        waitFor("the message") { ShadowToast.getTextOfLatestToast() != null }
        assertEquals(activity.getString(R.string.video_subtitles_too_large), ShadowToast.getTextOfLatestToast())
        assertNull(subtitles.activeFile)
    }

    @Test
    fun offTakesTheFileAwayAndSwitchesTheTracksOff() {
        file("Urlaub.srt", "1\n00:00:00,000 --> 00:00:05,000\nHallo\n")
        val id = play(expectedFiles = 1)
        load(fileChoice())
        subtitles.choose(SubtitleChoice.Off)
        assertNull(subtitles.activeFile)
        assertEquals(emptyList<Cue>(), shownCues())
        assertTrue(C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes)
        assertEquals(SubtitleChoice.Off, subtitles.currentChoice())
        assertEquals(SubtitleChoice.Off, store.read(id)?.choice)
    }

    @Test
    fun understandingTurnsOnAFileInTheViewersLanguageWithoutRememberingIt() {
        Locale.setDefault(Locale.GERMANY)
        file("Urlaub.en.srt", "1\n00:00:00,000 --> 00:00:05,000\nHello\n")
        file("Urlaub.de.srt", "1\n00:00:00,000 --> 00:00:05,000\nHallo\n")
        val id = play(expectedFiles = 2)
        assertTrue(subtitles.turnOnForUnderstanding())
        waitFor("the German file") { subtitles.activeFile != null }
        assertEquals("Urlaub.de.srt", subtitles.activeFile?.fileName)
        assertEquals("Hallo", shownText())
        assertNull(store.read(id))
        // Already showing: nothing changes.
        assertTrue(subtitles.turnOnForUnderstanding())
        assertEquals("Urlaub.de.srt", subtitles.activeFile?.fileName)
    }

    @Test
    fun understandingWithoutAnySubtitlesSaysSo() {
        play()
        assertFalse(subtitles.turnOnForUnderstanding())
        assertEquals(SubtitleChoice.Off, subtitles.currentChoice())
    }

    @Test
    fun aRememberedFileFromAnotherFolderIsOfferedAgain() {
        val elsewhere = File(temp.newFolder("Downloads"), "eigene.srt").apply {
            writeText("1\n00:00:00,000 --> 00:00:05,000\nHallo\n")
        }
        val film = File(folder, "Urlaub.mp4")
        store.write(uri(film), SubtitleStore.Entry(SubtitleChoice.File(uri(elsewhere))))
        play(expectedFiles = 1)
        assertEquals("eigene.srt", subtitles.file(fileChoice())?.fileName)
        assertNull(subtitles.choices()[1].language)
    }

    @Test
    fun fastTextSlowsTheFilmAndTheViewersSpeedComesBack() {
        Settings.VIDEO_SUBTITLE_SLOW_DOWN.putValue(true)
        file("Urlaub.srt", "1\n00:00:00,000 --> 00:00:00,500\nEin viel zu langer Satz für eine halbe Sekunde\n\n" +
            "2\n00:00:01,000 --> 00:00:05,000\nRuhig\n")
        play(expectedFiles = 1)
        load(fileChoice())
        assertEquals(ReadingAid.SLOW_FACTOR, player.playbackParameters.speed, 0.001f)
        // The saved state and "hold for 2x" see the viewer's own speed.
        assertEquals(1f, subtitles.userSpeed(player.playbackParameters.speed), 0.001f)

        subtitles.choose(SubtitleChoice.Off)
        assertEquals(1f, player.playbackParameters.speed, 0.001f)
        assertEquals(1.5f, subtitles.userSpeed(1.5f), 0.001f)
    }

    @Test
    fun aNewStyleReadsTheFileOnScreenAgain() {
        file("Urlaub.srt", "1\n00:00:00,000 --> 00:00:05,000\n<font color=\"#ff0000\">Rot</font>\n")
        play(expectedFiles = 1)
        load(fileChoice())
        // Without the file's own styles its colour goes; the chosen look wins.
        val plain = shownCues().single().text as Spanned
        assertEquals(0, plain.getSpans(0, plain.length, ForegroundColorSpan::class.java).size)

        subtitles.style = subtitles.style.copy(fileStyles = true)
        assertTrue(store.style.fileStyles)
        waitFor("the file read with its colours") {
            (shownCues().singleOrNull()?.text as? Spanned)
                ?.let { it.getSpans(0, it.length, ForegroundColorSpan::class.java).isNotEmpty() } == true
        }
        assertEquals("Rot", shownText())
    }

    @Test
    fun anotherFilmDropsTheFileOfTheFirst() {
        file("Urlaub.srt", "1\n00:00:00,000 --> 00:00:05,000\nHallo\n")
        play(expectedFiles = 1)
        load(fileChoice())
        var dismissed = false
        subtitles.dismissSheet = { dismissed = true }
        play("Anderer.mp4")
        assertTrue(dismissed)
        assertNull(subtitles.activeFile)
        assertEquals(emptyList<Cue>(), shownCues())
        assertEquals(SubtitleChoice.Off, subtitles.currentChoice())
    }

    companion object {
        private const val SCHEME = "nio-test"
    }
}
