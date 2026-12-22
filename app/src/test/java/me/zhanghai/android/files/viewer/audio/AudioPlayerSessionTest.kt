/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.audio

import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.view.View
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.media3.common.Player
import androidx.core.view.isVisible
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.filejob.NioTestFileSystem
import androidx.media3.session.MediaSessionService
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.time.Duration
import me.zhanghai.android.files.R
import me.zhanghai.android.files.player.AudioPlaybackService
import me.zhanghai.android.files.player.AudioPlaybackServicePlayingTest
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.theme.night.NightModeHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.android.controller.ServiceController

/**
 * The music player screen connected to the real playback service: a song another app shares plays, the controls drive
 * the session, and the queue sheet lists the songs and plays the one tapped.
 */
@RunWith(RobolectricTestRunner::class)
class AudioPlayerSessionTest {
    class SongProvider : ContentProvider() {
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
    private lateinit var service: ServiceController<AudioPlaybackService>
    private val controllers = mutableListOf<ActivityController<AudioPlayerActivity>>()

    @Before
    fun setUp() {
        useRobolectricApplication()
        NightModeHelper.initialize(context)
        wav = File.createTempFile("song", ".wav").apply { writeBytes(AudioPlaybackServicePlayingTest.tone(seconds = 30)) }
        Robolectric.setupContentProvider(SongProvider::class.java, AUTHORITY)
        service = Robolectric.buildService(AudioPlaybackService::class.java).create()
        val component = ComponentName(context, AudioPlaybackService::class.java)
        val binder = service.get().onBind(Intent(MediaSessionService.SERVICE_INTERFACE).setComponent(component))
        shadowOf(context).setComponentNameAndServiceForBindService(component, binder)
    }

    @After
    fun tearDown() {
        controllers.forEach { runCatching { it.pause().stop().destroy() } }
        runCatching { service.destroy() }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        wav.delete()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out: $what" }
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
        }
    }

    private fun song(name: String) = Uri.parse("content://$AUTHORITY/$name.wav")

    private fun launchShared(name: String = "Nachtfahrt"): AudioPlayerActivity {
        val intent = AudioPlayerActivity.createSessionIntent(context).setData(song(name))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val controller = Robolectric.buildActivity(AudioPlayerActivity::class.java, intent).setup()
        controllers += controller
        val activity = controller.get()
        waitFor("the song playing") { activity.queuePlayer()?.isPlaying == true }
        return activity
    }

    private fun AudioPlayerActivity.player(): Player = queuePlayer()!!

    private fun AudioPlayerActivity.lyricsView(): PlayerLyricsView {
        fun find(view: View): PlayerLyricsView? {
            if (view is PlayerLyricsView) return view
            if (view is android.view.ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i))?.let { return it }
            return null
        }
        return find(window.decorView)!!
    }

    private fun AudioPlayerActivity.addSongs(vararg names: String) {
        player().addMediaItems(names.map { AudioPlaybackService.mediaItem(song(it).toString(), "$it.wav") })
        waitFor("the queue") { player().mediaItemCount == names.size + 1 }
        idle()
    }

    private fun AudioPlayerActivity.openQueue(): RecyclerView {
        findViewById<Toolbar>(R.id.toolbar).menu.performIdentifierAction(R.id.actionQueue, 0)
        idle()
        val sheet = supportFragmentManager.findFragmentByTag(PlayerQueueSheet.TAG) as PlayerQueueSheet
        val list = (sheet.requireView() as android.view.ViewGroup).getChildAt(1) as RecyclerView
        list.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.EXACTLY)
        )
        list.layout(0, 0, 1080, 4000)
        return list
    }

    private fun RecyclerView.row(position: Int): View {
        measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.EXACTLY)
        )
        layout(0, 0, 1080, 4000)
        return findViewHolderForAdapterPosition(position)!!.itemView
    }

    private fun RecyclerView.titles(): List<String> =
        (0 until adapter!!.itemCount).map { row(it).findViewById<TextView>(R.id.title).text.toString() }

    @Test
    fun aSharedSongPlaysAndTheScreenShowsIt() {
        val activity = launchShared()
        waitFor("the title") { activity.findViewById<TextView>(R.id.title).text.toString() == "Nachtfahrt.wav" }
        assertEquals(activity.getString(R.string.audio_player_pause), activity.findViewById<View>(R.id.playPause).contentDescription)
        // A shared song is not Ordo's file: no tags to edit, nothing to delete.
        val menu = activity.findViewById<Toolbar>(R.id.toolbar).menu
        assertFalse(menu.findItem(R.id.actionEditTags).isVisible)
        assertFalse(menu.findItem(R.id.actionDelete).isVisible)
    }

    @Test
    fun theControlsDriveTheSession() {
        val activity = launchShared()
        activity.addSongs("Zwei")
        val player = activity.player()
        activity.findViewById<View>(R.id.next).performClick()
        waitFor("the second song") { player.currentMediaItemIndex == 1 }
        // The session grants "previous" a moment after the new index arrives.
        waitFor("previous allowed") { player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) }
        activity.findViewById<View>(R.id.previous).performClick()
        waitFor("the first song") { player.currentMediaItemIndex == 0 }
        activity.findViewById<View>(R.id.shuffle).performClick()
        waitFor("shuffle") { player.shuffleModeEnabled }
        waitFor("shuffle shown") { activity.findViewById<View>(R.id.shuffle).isActivated }
        activity.findViewById<View>(R.id.shuffle).performClick()
        waitFor("shuffle off") { !player.shuffleModeEnabled }
        activity.findViewById<View>(R.id.repeat).performClick()
        waitFor("repeat all") { player.repeatMode == Player.REPEAT_MODE_ALL }
        activity.findViewById<View>(R.id.repeat).performClick()
        waitFor("repeat one") { player.repeatMode == Player.REPEAT_MODE_ONE }
        waitFor("repeat one shown") {
            activity.findViewById<View>(R.id.repeat).contentDescription == activity.getString(R.string.audio_player_repeat_one)
        }
        activity.findViewById<View>(R.id.repeat).performClick()
        waitFor("repeat off") { player.repeatMode == Player.REPEAT_MODE_OFF }
        activity.findViewById<View>(R.id.playPause).performClick()
        waitFor("paused") { !player.playWhenReady }
        waitFor("the play button") {
            activity.findViewById<View>(R.id.playPause).contentDescription == activity.getString(R.string.audio_player_play)
        }
    }

    @Test
    fun theQueueSheetListsTheSongsAndATapPlaysOne() {
        val activity = launchShared("Eins")
        activity.addSongs("Zwei", "Drei")
        val list = activity.openQueue()
        assertEquals(3, list.adapter!!.itemCount)
        assertEquals(listOf("Eins.wav", "Zwei.wav", "Drei.wav"), list.titles())
        // Exactly the playing row is marked.
        waitFor("the playing row marked") { (0 until 3).count { list.row(it).isSelected } == 1 }
        assertTrue(list.row(activity.player().currentMediaItemIndex).isSelected)
        list.row(2).performClick()
        waitFor("the third song") { activity.player().currentMediaItemIndex == 2 }
    }

    @Test
    fun aSidecarLrcOffersTheLyricsAndBackClosesThem() {
        if (FileSystemProvider.installedProviders().none { it.scheme == "nio-test" }) {
            FileSystemProvider.installProvider(NioTestFileSystem().provider())
        }
        val folder = java.nio.file.Files.createTempDirectory("lyrics").toFile()
        val song = File(folder, "Lied.wav").apply { writeBytes(wav.readBytes()) }
        File(folder, "Lied.lrc").writeText("[00:00.50]Erste Zeile\n[00:20.00]Zweite Zeile")
        val activity = launchShared()
        val player = activity.player()
        // Read through a test file system: Ordo's own Linux provider needs Android's native code.
        player.setMediaItem(AudioPlaybackService.mediaItem("nio-test://${song.absolutePath}"))
        player.prepare()
        player.play()
        val toolbar = activity.findViewById<Toolbar>(R.id.toolbar)
        waitFor("the lyrics offered") { toolbar.menu.findItem(R.id.actionLyrics).isVisible }
        toolbar.menu.performIdentifierAction(R.id.actionLyrics, 0)
        idle()
        val lyrics = activity.lyricsView()
        assertTrue(lyrics.isVisible)
        val lines = (lyrics.getChildAt(0) as RecyclerView).adapter!!
        assertEquals(2, lines.itemCount)
        activity.onBackPressedDispatcher.onBackPressed()
        idle()
        assertFalse(activity.isFinishing)
        waitFor("the lyrics closed") { !lyrics.isVisible }
        folder.deleteRecursively()
    }

    @Test
    fun theSleepTimerFromTheSoundSheetRunsInTheSession() {
        val intent = AudioPlayerActivity.withSoundSheet(
            AudioPlayerActivity.createSessionIntent(context).setData(song("Abend"))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            sleepTimer = true
        )
        val controller = Robolectric.buildActivity(AudioPlayerActivity::class.java, intent).setup()
        controllers += controller
        val activity = controller.get()
        waitFor("the song playing") { activity.queuePlayer()?.isPlaying == true }
        val sheet = activity.supportFragmentManager.findFragmentByTag(AudioSoundSettingsSheet.TAG) as AudioSoundSettingsSheet
        val fifteen = sheet.requireView().findViewById<com.google.android.material.button.MaterialButton>(R.id.sleepOption1)
        fifteen.performClick()
        var status: AudioPlayerActivity.SoundStatus? = null
        waitFor("the timer running") {
            activity.querySoundStatus { status = it }
            status?.sleepActive == true
        }
        assertEquals(15, status!!.sleepMinutes)
        assertFalse(status!!.sleepAtEndOfTrack)
        waitFor("the button checked") { fifteen.isChecked }
        // "Off" ends it again.
        sheet.requireView().findViewById<View>(R.id.sleepOption0).performClick()
        status = null
        waitFor("the timer off") {
            activity.querySoundStatus { status = it }
            status?.sleepActive == false
        }
    }

    @Test
    fun theSecondTapDoesNotStackASecondQueue() {
        val activity = launchShared()
        activity.openQueue()
        activity.findViewById<Toolbar>(R.id.toolbar).menu.performIdentifierAction(R.id.actionQueue, 0)
        idle()
        assertEquals(1, activity.supportFragmentManager.fragments.count { it is PlayerQueueSheet })
    }

    private fun soundSheet(): Pair<AudioPlayerActivity, View> {
        val intent = AudioPlayerActivity.withSoundSheet(
            AudioPlayerActivity.createSessionIntent(context).setData(song("Abend"))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            sleepTimer = false
        )
        val controller = Robolectric.buildActivity(AudioPlayerActivity::class.java, intent).setup()
        controllers += controller
        val activity = controller.get()
        waitFor("the song playing") { activity.queuePlayer()?.isPlaying == true }
        val sheet = activity.supportFragmentManager.findFragmentByTag(AudioSoundSettingsSheet.TAG) as AudioSoundSettingsSheet
        return activity to sheet.requireView()
    }

    @Test
    fun everyEffectCardSwitchesOnAndStepsItsValue() {
        val saved = me.zhanghai.android.files.player.AudioSettingsStore.read()
        try {
            val (_, sheet) = soundSheet()
            val cards = listOf(
                R.id.bassCard, R.id.crossfeedCard, R.id.widthCard, R.id.reverbCard, R.id.warmthCard, R.id.clarityCard,
                R.id.highsCard
            )
            for (id in cards) {
                val card = sheet.findViewById<View>(id)
                val name = sheet.resources.getResourceEntryName(id)
                card.findViewById<android.widget.CompoundButton>(R.id.toggle).isChecked = true
                idle()
                val stepper = card.findViewById<View>(R.id.stepper)
                val value = stepper.findViewById<TextView>(R.id.stepValue)
                // From the lowest step up once and back: every value has a step above it.
                repeat(6) { stepper.findViewById<View>(R.id.stepMinus).performClick() }
                idle()
                val lowest = value.text.toString()
                stepper.findViewById<View>(R.id.stepPlus).performClick()
                idle()
                assertTrue("$name: $lowest", value.text.toString() != lowest)
                stepper.findViewById<View>(R.id.stepMinus).performClick()
                idle()
                assertEquals(name, lowest, value.text.toString())
            }
            val stored = me.zhanghai.android.files.player.AudioSettingsStore.read()
            assertTrue(stored.bassBoostEnabled && stored.crossfeedEnabled && stored.widthEnabled && stored.reverbEnabled)
            assertTrue(stored.warmthEnabled && stored.clarityEnabled && stored.highsEnabled)
        } finally {
            me.zhanghai.android.files.player.AudioSettingsStore.write(saved)
        }
    }

    @Test
    fun aWideLandscapeScreenSplitsTheSoundSheetIntoTwoPanes() {
        org.robolectric.RuntimeEnvironment.setQualifiers("w900dp-h500dp-land")
        val (_, sheet) = soundSheet()
        val left = sheet.findViewById<View>(R.id.klangLeftPane)
        val right = sheet.findViewById<View>(R.id.klangRightPane)
        assertTrue(left != null && right != null)
        // The equalizer on the left, the effects on the right.
        assertTrue((right as android.view.ViewGroup).findViewById<View>(R.id.bassCard) != null)
        assertTrue((left as android.view.ViewGroup).findViewById<View>(R.id.bassCard) == null)
    }

    @Test
    fun theSeekBarSeeksOnATapOrAHoldButNotOnASwipe() {
        val activity = launchShared()
        val player = activity.player()
        player.pause()
        waitFor("paused with a length") { !player.isPlaying && player.duration > 0 }
        val bar = activity.findViewById<PlayerSeekSlider>(R.id.seekBar)
        fun at(share: Float) = bar.trackSidePadding + bar.trackWidth * share
        fun inRange(share: Float) = (player.currentPosition - player.duration * share).let { kotlin.math.abs(it) } <
            player.duration / 10

        // A swipe that starts on the bar is a scroll of the screen.
        player.seekTo(0)
        waitFor("at the start") { player.currentPosition == 0L }
        var down = android.os.SystemClock.uptimeMillis()
        touch(bar, android.view.MotionEvent.ACTION_DOWN, at(0.2f), down)
        touch(bar, android.view.MotionEvent.ACTION_MOVE, at(0.5f), down)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PlayerSeekSlider.HOLD_MS * 2))
        touch(bar, android.view.MotionEvent.ACTION_UP, at(0.5f), down)
        idle()
        assertEquals(0L, player.currentPosition)

        // A quick tap seeks where it lifted.
        down = android.os.SystemClock.uptimeMillis()
        touch(bar, android.view.MotionEvent.ACTION_DOWN, at(0.8f), down)
        touch(bar, android.view.MotionEvent.ACTION_UP, at(0.8f), down)
        waitFor("at 80 %") { inRange(0.8f) }

        // Held still, the thumb is grabbed (and widens), follows the finger and seeks on the lift.
        val restWidth = bar.thumbWidth
        down = android.os.SystemClock.uptimeMillis()
        touch(bar, android.view.MotionEvent.ACTION_DOWN, at(0.3f), down)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PlayerSeekSlider.HOLD_MS + 20))
        assertTrue(bar.isGrabbed)
        assertEquals(restWidth * 2, bar.thumbWidth)
        touch(bar, android.view.MotionEvent.ACTION_MOVE, at(0.4f), down)
        touch(bar, android.view.MotionEvent.ACTION_UP, at(0.4f), down)
        assertFalse(bar.isGrabbed)
        assertEquals(restWidth, bar.thumbWidth)
        waitFor("at 40 %") { inRange(0.4f) }
    }

    private fun touch(view: View, action: Int, x: Float, downTime: Long = android.os.SystemClock.uptimeMillis()) {
        val now = android.os.SystemClock.uptimeMillis()
        val event = android.view.MotionEvent.obtain(downTime, now, action, x, view.height / 2f, 0)
        view.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun AudioPlayerActivity.textView(text: Int): TextView? {
        fun find(view: View): TextView? = when {
            view is TextView && view.text.toString() == getString(text) -> view
            view is android.view.ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
            else -> null
        }
        return find(window.decorView)
    }

    private fun doubleTap(view: View, x: Float) {
        repeat(2) {
            val down = android.os.SystemClock.uptimeMillis()
            touch(view, android.view.MotionEvent.ACTION_DOWN, x, down)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            touch(view, android.view.MotionEvent.ACTION_UP, x, down)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40))
        }
    }

    @Test
    fun aDoubleTapOnTheCoverJumpsTenSecondsAndSaysSo() {
        val activity = launchShared()
        val player = activity.player()
        player.pause()
        player.seekTo(15_000)
        waitFor("paused at 15 s") { !player.isPlaying && player.currentPosition == 15_000L && player.duration > 0 }
        val cover = activity.findViewById<View>(R.id.artworkCard)
        doubleTap(cover, cover.width * 0.9f)
        waitFor("10 s ahead") { player.currentPosition == 25_000L }
        // A bubble on that side names the jump.
        assertTrue(activity.textView(R.string.audio_player_seek_forward) != null)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
        doubleTap(cover, cover.width * 0.1f)
        waitFor("back at 15 s") { player.currentPosition == 15_000L }
        assertTrue(activity.textView(R.string.audio_player_seek_back) != null)
    }

    @Test
    fun aSwipeAcrossTheCoverChangesTheSong() {
        val activity = launchShared()
        activity.addSongs("Zwei")
        val player = activity.player()
        val cover = activity.findViewById<View>(R.id.artworkCard)
        fun swipe(from: Float, to: Float) {
            val down = android.os.SystemClock.uptimeMillis()
            touch(cover, android.view.MotionEvent.ACTION_DOWN, cover.width * from, down)
            for (step in 1..5) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
                touch(cover, android.view.MotionEvent.ACTION_MOVE, cover.width * (from + (to - from) * step / 5), down)
            }
            touch(cover, android.view.MotionEvent.ACTION_UP, cover.width * to, down)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        }
        swipe(0.9f, 0.1f)
        waitFor("the next song") { player.currentMediaItemIndex == 1 }
        waitFor("previous allowed") { player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) }
        // The cover is back in its place for the new song.
        waitFor("the cover settled") { cover.translationX == 0f && cover.alpha == 1f }
        swipe(0.1f, 0.9f)
        waitFor("the first song again") { player.currentMediaItemIndex == 0 }
        // A short drag springs back and changes nothing.
        swipe(0.5f, 0.4f)
        assertEquals(0, player.currentMediaItemIndex)
        waitFor("the cover settled") { cover.translationX == 0f }
    }

    companion object {
        private const val AUTHORITY = "test.songs"
        private lateinit var wav: File
    }
}
