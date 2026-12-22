/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.video.network

import android.content.Context
import android.net.Uri
import android.os.Looper
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.BaseMediaSource
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.Allocator
import java.io.IOException
import java.time.Duration
import me.zhanghai.android.files.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * A film from a server on a real ExoPlayer: the calm loading pill while it buffers, "Reconnecting" after a failed
 * load, "Server not reachable" with a retry, and nothing of it for a local file. The server is a source that never
 * delivers, so the player stays buffering for as long as the test wants.
 */
@RunWith(RobolectricTestRunner::class)
class VideoNetworkPlaybackTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val players = mutableListOf<ExoPlayer>()

    @After
    fun tearDown() {
        players.forEach(ExoPlayer::release)
    }

    private fun idleFor(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** A server that never answers: the player waits in BUFFERING. */
    private class SilentSource(private val item: MediaItem) : BaseMediaSource() {
        override fun getMediaItem(): MediaItem = item
        override fun prepareSourceInternal(mediaTransferListener: TransferListener?) {}
        override fun maybeThrowSourceInfoRefreshError() {}
        override fun createPeriod(id: MediaSource.MediaPeriodId, allocator: Allocator, startPositionUs: Long): MediaPeriod =
            throw UnsupportedOperationException()
        override fun releasePeriod(mediaPeriod: MediaPeriod) {}
        override fun releaseSourceInternal() {}
    }

    private fun start(uri: String): Triple<VideoNetworkPlayback, ExoPlayer, FrameLayout> {
        val network = VideoNetworkPlayback.forUri(uri)
        val player = network.applyTo(ExoPlayer.Builder(context), context).build().also(players::add)
        val root = FrameLayout(context)
        network.attach(player, root)
        return Triple(network, player, root)
    }

    private fun FrameLayout.pill(): TextView? = (0 until childCount).map(::getChildAt).filterIsInstance<TextView>()
        .singleOrNull()

    @Test
    fun aBufferingServerFilmShowsTheLoadingPillAndThenTheReconnect() {
        val uri = "smb://nas/Filme/Urlaub.mkv"
        val (network, player, root) = start(uri)
        assertTrue(network.isNetwork)
        val pill = root.pill()!!
        assertFalse(pill.isShown)

        player.setMediaSource(SilentSource(MediaItem.fromUri(uri)))
        player.prepare()
        idleFor(100)
        assertEquals(Player.STATE_BUFFERING, player.playbackState)
        // Short waits show nothing.
        assertFalse(pill.isVisible)
        idleFor(1_000)
        assertTrue(pill.isVisible)
        assertTrue(pill.text.toString(), pill.text.startsWith("Loading … 0 %"))

        player.analyticsCollector.onLoadError(
            0, null, LoadEventInfo(1, DataSpec(Uri.parse(uri)), 0), MediaLoadData(C.DATA_TYPE_MEDIA),
            IOException("gone"), false
        )
        idleFor(600)
        assertEquals(context.getString(R.string.video_network_reconnecting), pill.text.toString())

        player.stop()
        idleFor(100)
        assertFalse(pill.isVisible)
        network.release()
    }

    @Test
    fun anUnreachableServerSaysSoAndTheMissingFilmToo() {
        val (network, player, _) = start("sftp://server/film.mp4")
        assertEquals(
            context.getString(R.string.video_network_error_unreachable),
            network.errorMessage(context, PlaybackException("x", null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        )
        assertEquals(
            context.getString(R.string.video_network_error_missing),
            network.errorMessage(context, PlaybackException("x", null, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))
        )
        // The player's own words for everything else.
        assertNull(network.errorMessage(context, PlaybackException("x", null, PlaybackException.ERROR_CODE_IO_NO_PERMISSION)))
        assertNull(network.errorMessage(context, PlaybackException("x", null, PlaybackException.ERROR_CODE_DECODING_FAILED)))
        // The retry after 10 s finds no error to recover from: the player stays as it was.
        idleFor(11_000)
        assertEquals(Player.STATE_IDLE, player.playbackState)
        network.release()
    }

    @Test
    fun aLocalFilmKeepsMedia3sDefaults() {
        val (network, player, root) = start("file:///sdcard/Movies/Urlaub.mp4")
        assertFalse(network.isNetwork)
        assertEquals(VideoBuffering.LOCAL, network.config)
        assertNull(root.pill())
        assertNull(network.errorMessage(context, PlaybackException("x", null, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)))
        assertEquals(Player.STATE_IDLE, player.playbackState)
    }
}
