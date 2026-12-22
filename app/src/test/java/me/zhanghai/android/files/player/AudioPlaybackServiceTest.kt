/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.player

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.ListenableFuture
import java.io.File
import java.time.Duration
import java.util.concurrent.ExecutionException
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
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
 * Ordo Music's playback service without audio output: what it keeps of the queue, how the sleep timer fades and
 * pauses, resuming audiobooks, and who may control it. Requests go to the session callback as Media3 would hand them
 * over from a connected controller.
 */
@RunWith(RobolectricTestRunner::class)
class AudioPlaybackServiceTest {
    private val context = RuntimeEnvironment.getApplication()
    private val store = PlaybackStateStore(context)
    private lateinit var controller: ServiceController<AudioPlaybackService>
    private val own by lazy { controllerInfo(context.packageName, trusted = false) }
    private val tempFiles = mutableListOf<File>()

    @Before
    fun setUp() {
        useRobolectricApplication()
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) runCatching { controller.destroy() }
        tempFiles.forEach { it.delete() }
    }

    private fun startService(): MediaSession {
        controller = Robolectric.buildService(AudioPlaybackService::class.java).create()
        idle()
        return session()
    }

    private fun session(): MediaSession = controller.get().onGetSession(own)

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun idleFor(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun controllerInfo(packageName: String, trusted: Boolean) =
        MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            packageName, 0, 10_000, 1_000_000, 1, trusted, Bundle.EMPTY, true
        )

    // Media3 keeps the session's callback to itself; it is what a connected controller's requests reach.
    private fun MediaSession.callback(): MediaSession.Callback {
        val impl = MediaSession::class.java.getDeclaredField("impl").apply { isAccessible = true }.get(this)
        return Class.forName("androidx.media3.session.MediaSessionImpl").getDeclaredField("callback")
            .apply { isAccessible = true }.get(impl) as MediaSession.Callback
    }

    private fun until(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out" }
            Thread.sleep(5)
            idle()
        }
    }

    private fun <T> ListenableFuture<T>.await(): T {
        until { isDone }
        return get()
    }

    private fun command(
        session: MediaSession,
        action: String,
        args: Bundle = Bundle.EMPTY,
        from: MediaSession.ControllerInfo = own
    ): SessionResult = session.callback().onCustomCommand(session, from, SessionCommand(action, Bundle.EMPTY), args).await()

    private fun soundStatus(session: MediaSession): Bundle =
        command(session, AudioPlayerCommands.ACTION_GET_SOUND_STATUS).extras

    private fun sleep(session: MediaSession, minutes: Int, endOfTrack: Boolean = false) {
        val args = Bundle().apply {
            putInt(AudioPlayerCommands.EXTRA_SLEEP_MINUTES, minutes)
            putBoolean(AudioPlayerCommands.EXTRA_END_OF_TRACK, endOfTrack)
        }
        assertEquals(SessionResult.RESULT_SUCCESS, command(session, AudioPlayerCommands.ACTION_SLEEP_TIMER, args).resultCode)
    }

    private fun item(uri: String) = AudioPlaybackService.mediaItem(uri, "title")

    private fun tempFile(): File = File.createTempFile("book", ".m4b").also { tempFiles += it }

    @Test
    fun theQueueIsKeptWithoutForeignItemsAndTheModesSurviveARestart() {
        store.writeModes(PlaybackStateStore.Modes(true, Player.REPEAT_MODE_ALL))
        val player = startService().player
        assertTrue(player.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_ALL, player.repeatMode)
        assertFalse(AudioPlaybackService.hasItem.value!!)

        player.setMediaItems(
            listOf(item("smb://nas/a.mp3"), item("content://media/external/audio/7"), item("smb://nas/b.mp3")),
            2, 7_000L
        )
        idle()
        assertTrue(AudioPlaybackService.hasItem.value!!)
        val saved = store.read()!!
        // The content:// song of another app is not kept: its permission ends with that app's task.
        assertEquals(listOf("smb://nas/a.mp3", "smb://nas/b.mp3"), saved.paths)
        assertEquals(1, saved.currentIndex)
        assertEquals(7_000L, saved.positionMs)

        player.repeatMode = Player.REPEAT_MODE_ONE
        player.shuffleModeEnabled = false
        idle()
        assertEquals(PlaybackStateStore.Modes(false, Player.REPEAT_MODE_ONE), store.readModes())

        // Jumping to another song saves where the queue stands.
        player.seekTo(0, 3_000L)
        idle()
        assertEquals(0, store.read()!!.currentIndex)
        controller.get().onTaskRemoved(null)
        assertEquals(3_000L, store.read()!!.positionMs)

        controller.destroy()
        assertFalse(AudioPlaybackService.hasItem.value!!)
        assertEquals(listOf("smb://nas/a.mp3", "smb://nas/b.mp3"), store.read()!!.paths)
    }

    @Test
    fun aQueueOfOnlyForeignItemsLeavesNoSavedQueue() {
        store.writeQueue(listOf("smb://nas/old.mp3"))
        val player = startService().player
        player.setMediaItems(listOf(item("content://media/external/audio/7")))
        idle()
        assertNull(store.read())
    }

    @Test
    fun theSystemControlsShowTheSongsTitleOnceItIsKnown() {
        val player = startService().player
        player.setMediaItem(
            MediaItem.Builder().setMediaId("smb://nas/a.mp3").setUri("smb://nas/a.mp3")
                .setMediaMetadata(MediaMetadata.Builder().setDisplayTitle("a.mp3").setTitle("Song").build()).build()
        )
        idle()
        assertEquals("Song", player.mediaMetadata.displayTitle.toString())
        player.setMediaItem(item("smb://nas/b.mp3"))
        idle()
        assertEquals("title", player.mediaMetadata.displayTitle.toString())
    }

    @Test
    fun theSleepTimerFadesOutAndPauses() {
        val session = startService()
        val player = session.player
        player.setMediaItems(listOf(item("smb://nas/a.mp3")))
        player.play()
        idle()
        sleep(session, 1)
        val status = soundStatus(session)
        assertTrue(status.getBoolean(AudioPlayerCommands.EXTRA_SLEEP_ACTIVE))
        assertEquals(1, status.getInt(AudioPlayerCommands.EXTRA_SLEEP_MINUTES))
        assertFalse(status.getBoolean(AudioPlayerCommands.EXTRA_END_OF_TRACK))
        assertTrue(status.getLong(AudioPlayerCommands.EXTRA_SLEEP_REMAINING_MS) in 1..60_000)

        idleFor(45_000L)
        assertEquals(1f, player.volume)
        // The last ten seconds fade out.
        idleFor(10_000L)
        assertTrue(player.volume in 0.3f..0.7f)
        assertTrue(player.playWhenReady)
        idleFor(6_000L)
        assertFalse(player.playWhenReady)
        assertFalse(soundStatus(session).getBoolean(AudioPlayerCommands.EXTRA_SLEEP_ACTIVE))
        // The next song is heard at full volume again.
        assertEquals(1f, player.volume)
    }

    @Test
    fun theSleepTimerCanBeChangedToEndOfTrackAndCancelled() {
        val session = startService()
        session.player.setMediaItems(listOf(item("smb://nas/a.mp3")))
        idle()
        sleep(session, 30)
        sleep(session, 0, endOfTrack = true)
        var status = soundStatus(session)
        assertTrue(status.getBoolean(AudioPlayerCommands.EXTRA_SLEEP_ACTIVE))
        assertTrue(status.getBoolean(AudioPlayerCommands.EXTRA_END_OF_TRACK))
        assertEquals(0, status.getInt(AudioPlayerCommands.EXTRA_SLEEP_MINUTES))
        assertEquals(0L, status.getLong(AudioPlayerCommands.EXTRA_SLEEP_REMAINING_MS))
        // The length of the song is not known yet: nothing fades.
        idleFor(1_000L)
        assertEquals(1f, session.player.volume)

        sleep(session, 0)
        status = soundStatus(session)
        assertFalse(status.getBoolean(AudioPlayerCommands.EXTRA_SLEEP_ACTIVE))
        assertFalse(status.getBoolean(AudioPlayerCommands.EXTRA_END_OF_TRACK))
    }

    @Test
    fun closeEmptiesTheSessionButKeepsTheSavedQueue() {
        val session = startService()
        session.player.setMediaItems(listOf(item("smb://nas/a.mp3"), item("smb://nas/b.mp3")), 1, 0L)
        idle()
        sleep(session, 10)
        assertEquals(SessionResult.RESULT_SUCCESS, command(session, AudioPlayerCommands.ACTION_CLOSE).resultCode)
        assertEquals(0, session.player.mediaItemCount)
        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
        assertEquals(listOf("smb://nas/a.mp3", "smb://nas/b.mp3"), store.read()!!.paths)
        assertFalse(soundStatus(session).getBoolean(AudioPlayerCommands.EXTRA_SLEEP_ACTIVE))
    }

    @Test
    fun anAudiobookContinuesWhereItStoppedAndCanStartOver() {
        val book = tempFile().toURI().toString()
        LongFormPositionStore(context).save(book, 600_000L, 3_600_000L, System.currentTimeMillis())
        val session = startService()
        val callback = session.callback()

        val result = callback.onSetMediaItems(session, own, listOf(item(book)), C.INDEX_UNSET, C.TIME_UNSET).await()
        assertEquals(0, result.startIndex)
        assertEquals(600_000L, result.startPositionMs)

        session.player.setMediaItems(result.mediaItems, result.startIndex, result.startPositionMs)
        idle()
        assertEquals(book, session.sessionExtras.getString(AudioPlayerCommands.EXTRA_RESUMED_MEDIA_ID))
        assertEquals(600_000L, session.sessionExtras.getLong(AudioPlayerCommands.EXTRA_RESUMED_POSITION_MS))

        // "From the beginning": another song's request changes nothing, this one's goes to 0 and forgets the place.
        val args = Bundle().apply { putString(AudioPlayerCommands.EXTRA_MEDIA_ID, "smb://nas/other.mp3") }
        command(session, AudioPlayerCommands.ACTION_RESTART_FROM_BEGINNING, args)
        assertEquals(600_000L, session.player.currentPosition)
        args.putString(AudioPlayerCommands.EXTRA_MEDIA_ID, book)
        command(session, AudioPlayerCommands.ACTION_RESTART_FROM_BEGINNING, args)
        idle()
        assertEquals(0L, session.player.currentPosition)
        assertNull(session.sessionExtras.getString(AudioPlayerCommands.EXTRA_RESUMED_MEDIA_ID))
        val again = callback.onSetMediaItems(session, own, listOf(item(book)), C.INDEX_UNSET, C.TIME_UNSET).await()
        assertEquals(C.TIME_UNSET, again.startPositionMs)
    }

    @Test
    fun aDeletedAudiobookStartsAtItsRequestedPositionAndIsForgotten() {
        val file = tempFile()
        val book = file.toURI().toString()
        LongFormPositionStore(context).save(book, 600_000L, 3_600_000L, System.currentTimeMillis())
        file.delete()
        val session = startService()
        val result = session.callback().onSetMediaItems(session, own, listOf(item(book)), 0, 0L).await()
        assertEquals(0L, result.startPositionMs)
        assertEquals(0, result.startIndex)
        until { LongFormPositionStore(context).read().none { it.pathUri == book } }
    }

    @Test
    fun anExplicitStartIsKept() {
        val book = tempFile().toURI().toString()
        LongFormPositionStore(context).save(book, 600_000L, 3_600_000L, System.currentTimeMillis())
        val session = startService()
        // A restored queue starts at its own saved position, not at the audiobook's.
        val result = session.callback().onSetMediaItems(session, own, listOf(item(book)), 0, 42_000L).await()
        assertEquals(42_000L, result.startPositionMs)
    }

    @Test
    fun resumingRestoresOnlyWhatIsStillThere() {
        val session = startService()
        val callback = session.callback()
        var resumed = callback.onPlaybackResumption(session, own, true).await()
        assertTrue(resumed.mediaItems.isEmpty())

        // A content:// item cannot be opened any more; the queue moves on to the next one that is left.
        store.writeQueue(listOf("smb://nas/a.mp3", "content://media/external/audio/7", "smb://nas/b.mp3"))
        store.writePosition(1, 9_000L)
        resumed = callback.onPlaybackResumption(session, own, true).await()
        assertEquals(listOf("smb://nas/a.mp3", "smb://nas/b.mp3"), resumed.mediaItems.map { it.mediaId })
        assertEquals(1, resumed.startIndex)
        assertEquals(listOf("smb://nas/a.mp3", "smb://nas/b.mp3"), store.read()!!.paths)

        // Nothing left at all: the saved queue goes.
        store.writeQueue(listOf("content://media/external/audio/7"))
        resumed = callback.onPlaybackResumption(session, own, true).await()
        assertTrue(resumed.mediaItems.isEmpty())
        assertNull(store.read())
    }

    @Test
    fun otherAppsOnlyControlPlayback() {
        val session = startService()
        val callback = session.callback()
        val other = controllerInfo("com.example.remote", trusted = false)

        val ownConnection = callback.onConnect(session, own)
        assertTrue(ownConnection.availableSessionCommands.contains(AudioPlayerCommands.SLEEP_TIMER))
        assertTrue(ownConnection.availableSessionCommands.contains(AudioPlayerCommands.CLOSE))
        val otherConnection = callback.onConnect(session, other)
        assertFalse(otherConnection.availableSessionCommands.contains(AudioPlayerCommands.CLOSE))
        assertTrue(otherConnection.availablePlayerCommands.contains(Player.COMMAND_PLAY_PAUSE))
        assertFalse(otherConnection.availablePlayerCommands.contains(Player.COMMAND_CHANGE_MEDIA_ITEMS))
        assertFalse(otherConnection.availablePlayerCommands.contains(Player.COMMAND_SET_SHUFFLE_MODE))

        assertEquals(
            SessionResult.RESULT_ERROR_PERMISSION_DENIED,
            command(session, AudioPlayerCommands.ACTION_CLOSE, from = other).resultCode
        )
        assertEquals(SessionResult.RESULT_ERROR_NOT_SUPPORTED, command(session, "unknown").resultCode)

        // A file URI from another app is never opened with Ordo's file access.
        expectFailure<SecurityException>(callback.onAddMediaItems(session, other, listOf(item("file:///data/x.mp3"))))
        expectFailure<SecurityException>(
            callback.onSetMediaItems(session, other, listOf(item("file:///data/x.mp3")), 0, 0L)
        )
        // A search ("play X") needs a trusted controller such as the Assistant.
        val search = MediaItem.Builder()
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("Beatles").build()).build()
        expectFailure<SecurityException>(callback.onAddMediaItems(session, other, listOf(search)))
        val assistant = controllerInfo("com.google.android.googlequicksearchbox", trusted = true)
        // Nothing in the (empty) library matches: the request fails so the Assistant says so.
        expectFailure<NoSuchElementException>(callback.onSetMediaItems(session, assistant, listOf(search), 0, 0L))
        expectFailure<NoSuchElementException>(callback.onAddMediaItems(session, assistant, listOf(search)))

        // Ordo's own screen hands over its items unchanged.
        val items = listOf(item("smb://nas/a.mp3"))
        assertEquals(items, callback.onAddMediaItems(session, own, items).await())
    }

    @Test
    fun theOwnScreenCanReadTheSoundStatusAndApplySettings() {
        val session = startService()
        assertEquals(
            SessionResult.RESULT_SUCCESS, command(session, AudioPlayerCommands.ACTION_APPLY_SETTINGS).resultCode
        )
        val status = soundStatus(session)
        assertFalse(status.getBoolean(AudioPlayerCommands.EXTRA_SONG_BIT_PERFECT))
        assertFalse(status.getBoolean(AudioPlayerCommands.EXTRA_SLEEP_ACTIVE))
    }

    @Test
    fun headphonesComingAndGoingAreReportedToTheSoundSheet() {
        val session = startService()
        assertFalse(soundStatus(session).getBoolean(AudioPlayerCommands.EXTRA_HEADPHONES))
        val audio = shadowOf(context.getSystemService(AudioManager::class.java))
        val headphones = AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP).build()
        audio.addOutputDevice(headphones, true)
        idle()
        assertTrue(soundStatus(session).getBoolean(AudioPlayerCommands.EXTRA_HEADPHONES))
        audio.removeOutputDevice(headphones, true)
        idle()
        assertFalse(soundStatus(session).getBoolean(AudioPlayerCommands.EXTRA_HEADPHONES))
    }

    @Test
    fun aPlayingQueueIsSavedAndPausedThroughTheSession() {
        val session = startService()
        val player = session.player
        player.setMediaItems(listOf(item("smb://nas/a.mp3"), item("smb://nas/b.mp3")))
        player.play()
        idle()
        assertTrue(player.playWhenReady)
        player.pause()
        idle()
        assertFalse(player.playWhenReady)
        player.playWhenReady = true
        idle()
        assertTrue(player.playWhenReady)
        player.stop()
        idle()
        assertEquals(Player.STATE_IDLE, player.playbackState)
        // "Play next": right after the current song.
        player.addMediaItems(1, listOf(item("smb://nas/n.mp3")))
        idle()
        assertEquals("smb://nas/n.mp3", player.getMediaItemAt(1).mediaId)
        assertEquals(listOf("smb://nas/a.mp3", "smb://nas/n.mp3", "smb://nas/b.mp3"), store.read()!!.paths)
    }

    @Test
    fun mediaItemsAreNamedAfterTheirFile() {
        fun title(pathUri: String, known: String? = null) =
            AudioPlaybackService.mediaItem(pathUri, known).mediaMetadata.displayTitle.toString()
        assertEquals("b.mp3", title("smb://nas/music/b.mp3"))
        assertEquals("7", title("content://media/external/audio/7"))
        assertEquals("Known", title("content://x/1", "Known"))
        assertEquals("smb://nas/music/b.mp3", AudioPlaybackService.mediaItem("smb://nas/music/b.mp3").mediaId)
    }

    private inline fun <reified T : Throwable> expectFailure(future: ListenableFuture<*>) {
        try {
            future.await()
            fail("expected ${T::class.java.simpleName}")
        } catch (e: ExecutionException) {
            assertTrue(e.cause.toString(), e.cause is T)
        }
    }
}
