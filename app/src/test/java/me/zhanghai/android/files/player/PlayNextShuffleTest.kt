/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.player

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** "Play next" with shuffle on (#411): the songs follow the current one in the shuffle order too. */
@RunWith(RobolectricTestRunner::class)
class PlayNextShuffleTest {
    private fun item(id: String) = MediaItem.Builder().setUri("file:///m/$id.mp3").setMediaId(id).build()

    private fun playOrder(player: ExoPlayer): List<String> {
        val timeline = player.currentTimeline
        val order = mutableListOf<String>()
        var index = timeline.getFirstWindowIndex(true)
        while (index >= 0) {
            order += player.getMediaItemAt(index).mediaId
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
        }
        return order
    }

    @Test
    fun playNextWithShuffleOnPlaysTheNewSongsRightAfterTheCurrentOne() {
        val player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        try {
            player.setMediaItems((0 until 20).map { item("s$it") }, 5, 0L)
            player.shuffleModeEnabled = true
            player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(20, 7L))
            val before = playOrder(player)
            val index = player.currentMediaItemIndex + 1
            player.addMediaItems(index, listOf(item("n1"), item("n2")))
            keepPlayNextInShuffle(player, index, 2)

            val after = playOrder(player)
            val current = after.indexOf("s5")
            assertEquals(listOf("n1", "n2"), after.subList(current + 1, current + 3))
            assertEquals(before, after - listOf("n1", "n2"))
            assertEquals("n1", player.getMediaItemAt(player.nextMediaItemIndex).mediaId)
        } finally {
            player.release()
        }
    }
}
