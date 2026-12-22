/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.audio

import android.os.Bundle
import android.os.Looper
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.SessionCommand
import kotlin.random.Random
import me.zhanghai.android.files.player.AudioPlayerCommands
import me.zhanghai.android.files.player.AudioSettingsStore
import me.zhanghai.android.files.player.EqualizerPreset
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * [ControllerMusicActions] on a real player: "play" queues what the filter selects and starts it, "play next" and
 * "add to queue" insert after the current song or at the end, and the sleep timer and Klang preset go to the session
 * as its own commands.
 */
@RunWith(RobolectricTestRunner::class)
class ControllerMusicActionsTest {
    private lateinit var player: ExoPlayer
    private val sent = mutableListOf<Pair<SessionCommand, Bundle>>()
    private lateinit var savedSettings: me.zhanghai.android.files.player.AudioSettings

    private fun song(path: String, artist: String) = MusicSong(
        path, path.substringAfterLast('/').substringBeforeLast('.'), artist, "Album", 1, 200_000, 0, "audio/mpeg",
        null, null, 0, 0, 0
    )

    private val catalog = MusicCatalog(
        listOf(song("/m/a.mp3", "Anna"), song("/m/b.mp3", "Ben"), song("/m/c.mp3", "Anna"))
    )

    private lateinit var actions: ControllerMusicActions

    @Before
    fun setUp() {
        useRobolectricApplication()
        savedSettings = AudioSettingsStore.read()
        player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        actions = ControllerMusicActions(player, { command, args -> sent += command to args }, { catalog }, Random(1))
    }

    @After
    fun tearDown() {
        player.release()
        AudioSettingsStore.write(savedSettings)
    }

    private fun queue(): List<String> =
        (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId.substringAfterLast('/') }

    @Test
    fun playQueuesTheSelectionAndStarts() {
        assertEquals(2, actions.play(MusicFilter(artist = "anna")))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("a.mp3", "c.mp3"), queue())
        assertTrue(player.playWhenReady)
        // Nothing selected changes nothing.
        assertEquals(0, actions.play(MusicFilter(artist = "Nobody")))
        assertEquals(2, player.mediaItemCount)
        // Shuffled, every song of the selection is still there once.
        assertEquals(3, actions.play(MusicFilter(), shuffle = true))
        assertEquals(setOf("a.mp3", "b.mp3", "c.mp3"), queue().toSet())
    }

    @Test
    fun playNextGoesAfterTheCurrentSongAndAddToQueueToTheEnd() {
        actions.play(MusicFilter(artist = "Anna"))
        actions.addToQueue(listOf("/m/b.mp3"))
        assertEquals(listOf("a.mp3", "c.mp3", "b.mp3"), queue())
        actions.playNext(listOf("/m/x.mp3"))
        assertEquals(listOf("a.mp3", "x.mp3", "c.mp3", "b.mp3"), queue())
        actions.addToQueue(emptyList())
        assertEquals(4, player.mediaItemCount)
    }

    @Test
    fun theSleepTimerAndAKlangPresetGoToTheSession() {
        actions.setSleepTimer(30, endOfTrack = true)
        val (command, args) = sent.single()
        assertEquals(AudioPlayerCommands.SLEEP_TIMER, command)
        assertEquals(30, args.getInt(AudioPlayerCommands.EXTRA_SLEEP_MINUTES))
        assertTrue(args.getBoolean(AudioPlayerCommands.EXTRA_END_OF_TRACK))

        actions.setKlangPreset(EqualizerPreset.ROCK)
        assertEquals(AudioPlayerCommands.APPLY_SETTINGS, sent.last().first)
        val stored = AudioSettingsStore.read()
        assertTrue(stored.equalizerEnabled)
        assertEquals(EqualizerPreset.ROCK, stored.preset)
        assertEquals(EqualizerPreset.ROCK.gainsDb, stored.bandGainsDb)
    }
}
