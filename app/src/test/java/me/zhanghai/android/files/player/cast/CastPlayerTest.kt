/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.player.cast

import android.os.Looper
import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.PlayerTransferState
import java.io.IOException
import java.util.Collections
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * The queue while the TV plays: it starts where the phone was, moves on, repeats and shuffles like the phone, and
 * hands the same queue back. The client is never connected, so nothing goes over the network; what the receiver
 * would answer is fed in as media statuses.
 */
@RunWith(RobolectricTestRunner::class)
class CastPlayerTest {
    private val client = CastClient("tv", 8009, object : CastClient.Listener {})
    private val prepared: MutableList<String> = Collections.synchronizedList(mutableListOf())
    @Volatile private var failing = emptySet<String>()
    private val player = CastPlayer(client) { item ->
        prepared += item.mediaId
        if (item.mediaId in failing) throw IOException("gone")
        CastPlayer.Prepared(
            CastProtocol.Track("http://phone/${item.mediaId}", "audio/mpeg", item.mediaId, null, null, null),
            MediaMetadata.Builder().setTitle("tagged ${item.mediaId}").build()
        )
    }

    @After
    fun tearDown() {
        player.release()
        client.close()
    }

    private fun item(id: String) = MediaItem.Builder().setMediaId(id).setUri("file:///m/$id.mp3").build()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun until(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out" }
            Thread.sleep(5)
            idle()
        }
    }

    /** The file of [id] is served and its LOAD went out. */
    private fun loaded(id: String) = until { player.mediaMetadata.title == "tagged $id" }

    private fun status(state: String, idleReason: String? = null, seconds: Double = 0.0) {
        player.onMediaStatus(CastProtocol.MediaStatus(7, state, idleReason, seconds, 200.0, 0))
        idle()
    }

    private fun start(
        ids: List<String>,
        current: Int,
        positionMs: Long = 0L,
        shuffle: Boolean = false,
        repeat: Int = Player.REPEAT_MODE_OFF,
        order: IntArray? = null
    ) {
        player.start(
            PlayerTransferState.Builder()
                .setMediaItems(ids.map(::item))
                .setCurrentMediaItemIndex(current)
                .setCurrentPosition(positionMs)
                .setPlayWhenReady(true)
                .setShuffleModeEnabled(shuffle)
                .setRepeatMode(repeat)
                .build(),
            MediaMetadata.EMPTY, 0.5, false, order
        )
        idle()
    }

    private fun currentId() = player.getMediaItemAt(player.currentMediaItemIndex).mediaId

    private fun queue() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }

    @Test
    fun continuesWhereThePhoneWasAndMovesOnToTheEnd() {
        start(listOf("a", "b", "c"), current = 1, positionMs = 30_000L)
        assertEquals("b", currentId())
        assertEquals(30_000L, player.currentPosition)
        assertEquals(Player.STATE_BUFFERING, player.playbackState)
        loaded("b")
        status("PLAYING", seconds = 31.0)
        assertTrue(player.isPlaying)
        assertEquals(200_000L, player.duration)

        status("IDLE", "FINISHED")
        loaded("c")
        assertEquals("c", currentId())
        status("PLAYING")
        status("IDLE", "FINISHED")
        // The last song ended with repeat off: the queue stops there.
        assertEquals(Player.STATE_ENDED, player.playbackState)
        assertFalse(player.playWhenReady)
        assertEquals(listOf("b", "c"), prepared)

        // Play after the end starts that song again from its beginning.
        player.play()
        until { prepared.size == 3 }
        assertEquals("c", prepared.last())
    }

    @Test
    fun repeatAllWrapsAround() {
        start(listOf("a", "b"), current = 1, repeat = Player.REPEAT_MODE_ALL)
        loaded("b")
        status("PLAYING")
        status("IDLE", "FINISHED")
        loaded("a")
        assertEquals(0, player.currentMediaItemIndex)
        assertTrue(player.playWhenReady)
    }

    @Test
    fun repeatOnePlaysTheSameSongAgain() {
        // Media3's nextMediaItemIndex treats repeat-one as off (it is for the Next button); the end of the song is not.
        start(listOf("a", "b"), current = 0, repeat = Player.REPEAT_MODE_ONE)
        loaded("a")
        status("PLAYING")
        status("IDLE", "FINISHED")
        until { prepared.size == 2 }
        assertEquals(listOf("a", "a"), prepared)
        assertEquals("a", currentId())
        assertTrue(player.playWhenReady)
    }

    @Test
    fun statusesOfTheSongBeforeDoNotCountAsTheNewOnesAnswer() {
        start(listOf("a"), current = 0)
        loaded("a")
        // The TV first reports the end of what it played before, and a bare IDLE.
        status("IDLE", "INTERRUPTED")
        status("IDLE")
        assertEquals(Player.STATE_BUFFERING, player.playbackState)
        assertTrue(player.playWhenReady)
        status("BUFFERING")
        assertEquals(Player.STATE_BUFFERING, player.playbackState)
        status("PAUSED", seconds = 12.0)
        assertEquals(Player.STATE_READY, player.playbackState)
        assertFalse(player.playWhenReady)
        assertEquals(12_000L, player.currentPosition)

        // The receiver cannot play the file: an error the screen shows, not an endless spinner.
        status("IDLE", "ERROR")
        assertEquals(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, player.playerError?.errorCode)
        assertFalse(player.playWhenReady)
    }

    @Test
    fun theTvPlaysThePhonesShuffleOrderAndHandsItBack() {
        val order = intArrayOf(3, 0, 4, 1, 2)
        start(listOf("a", "b", "c", "d", "e"), current = 0, shuffle = true, order = order)
        assertEquals(listOf("d", "a", "e", "b", "c"), queue())
        assertEquals("a", currentId())
        assertEquals("e", player.getMediaItemAt(player.nextMediaItemIndex).mediaId)

        val (state, handedOrder) = player.handBack()
        assertEquals(listOf("a", "b", "c", "d", "e"), state.mediaItems.map { it.mediaId })
        assertEquals(0, state.currentMediaItemIndex)
        assertTrue(state.shuffleModeEnabled)
        // Paused: the phone does not start playing aloud.
        assertFalse(state.playWhenReady)
        assertArrayEquals(order, handedOrder)
    }

    @Test
    fun aBrokenShuffleOrderFallsBackToTheQueue() {
        start(listOf("a", "b", "c"), current = 2, shuffle = true, order = intArrayOf(0, 0, 1))
        assertEquals(listOf("a", "b", "c"), queue())
        assertEquals("c", currentId())
    }

    @Test
    fun shuffleOnAndOffKeepsTheCurrentSong() {
        start(listOf("a", "b", "c", "d", "e"), current = 2)
        player.shuffleModeEnabled = true
        // The current song leads the new order and every other song is still there.
        assertEquals(0, player.currentMediaItemIndex)
        assertEquals("c", currentId())
        assertEquals(setOf("a", "b", "c", "d", "e"), queue().toSet())

        // Added with shuffle on: still part of the queue the user built.
        player.addMediaItems(player.mediaItemCount, listOf(item("f")))
        player.shuffleModeEnabled = false
        assertEquals(listOf("a", "b", "c", "d", "e", "f"), queue())
        assertEquals("c", currentId())
        assertNull(player.handBack().second)
    }

    @Test
    fun editingTheQueueKeepsPlayingTheRightSong() {
        start(listOf("a", "b", "c"), current = 1)
        loaded("b")
        status("PLAYING")
        player.addMediaItems(0, listOf(item("x")))
        assertEquals(listOf("x", "a", "b", "c"), queue())
        assertEquals("b", currentId())
        player.moveMediaItem(3, 0)
        assertEquals(listOf("c", "x", "a", "b"), queue())
        assertEquals("b", currentId())
        player.removeMediaItem(0)
        assertEquals("b", currentId())

        // Removing the song that plays goes on with the one after it.
        player.removeMediaItem(player.currentMediaItemIndex)
        assertEquals(listOf("x", "a"), queue())
        until { prepared.size == 2 }
        assertEquals("a", prepared.last())

        player.clearMediaItems()
        assertEquals(Player.STATE_IDLE, player.playbackState)
    }

    @Test
    fun aNewQueueWhileCastingLoadsItsStartSong() {
        start(listOf("a"), current = 0)
        loaded("a")
        status("PLAYING")
        player.setMediaItems(listOf(item("p"), item("q"), item("r")), 1, 4_000L)
        loaded("q")
        assertEquals(listOf("p", "q", "r"), queue())
        assertEquals(4_000L, player.currentPosition)
    }

    @Test
    fun seekingWithinTheSongAsksTheTvAndAnotherSongIsLoaded() {
        start(listOf("a", "b"), current = 0)
        loaded("a")
        status("PAUSED", seconds = 31.0)
        player.seekTo(90_000L)
        assertEquals(90_000L, player.currentPosition)
        assertEquals(listOf("a"), prepared)

        player.seekTo(1, 5_000L)
        loaded("b")
        assertEquals(5_000L, player.currentPosition)
    }

    @Test
    fun aFileThatCannotBeServedShowsAnErrorAndPrepareTriesAgain() {
        failing = setOf("b")
        start(listOf("a", "b"), current = 1)
        until { player.playerError != null }
        assertEquals(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, player.playerError?.errorCode)
        assertFalse(player.playWhenReady)
        assertEquals(Player.STATE_IDLE, player.playbackState)

        failing = emptySet()
        player.prepare()
        loaded("b")
        assertNull(player.playerError)
        // A refusal of another request changes nothing; the refusal of this LOAD (the client's first request) does.
        player.onRequestFailed(99)
        idle()
        assertNull(player.playerError)
        player.onRequestFailed(1)
        idle()
        assertEquals(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, player.playerError?.errorCode)
    }

    @Test
    fun stopKeepsThePositionAndPlayLoadsAgain() {
        start(listOf("a"), current = 0)
        loaded("a")
        status("PLAYING", seconds = 42.0)
        player.stop()
        assertEquals(Player.STATE_IDLE, player.playbackState)
        assertTrue(player.currentPosition >= 42_000L)
        player.pause()
        player.play()
        until { prepared.size == 2 }
    }

    @Test
    fun theVolumeKeysSetTheTvsVolume() {
        start(listOf("a"), current = 0)
        assertEquals(DeviceInfo.PLAYBACK_TYPE_REMOTE, player.deviceInfo.playbackType)
        assertEquals(10, player.deviceVolume)
        player.increaseDeviceVolume(0)
        assertEquals(11, player.deviceVolume)
        player.setDeviceVolume(50, 0)
        assertEquals(CastPlayback.VOLUME_STEPS, player.deviceVolume)
        player.decreaseDeviceVolume(0)
        assertEquals(CastPlayback.VOLUME_STEPS - 1, player.deviceVolume)
        player.setDeviceMuted(true, 0)
        assertTrue(player.isDeviceMuted)

        // The TV's own remote changed it.
        player.onReceiverStatus(CastProtocol.ReceiverStatus("t", "s", 0.25, false))
        idle()
        assertEquals(5, player.deviceVolume)
        assertFalse(player.isDeviceMuted)
    }
}
