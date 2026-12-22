/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Delete in a player goes on with the next title, whatever the repeat mode (farm 1.1.1: "repeat one" went to the first). */
@RunWith(RobolectricTestRunner::class)
class ViewerDeleteQueueTest {
    private fun afterDelete(repeatMode: Int, shuffle: Boolean = false, start: Int = 1): List<String?> {
        val player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        try {
            player.setMediaItems(listOf("a", "b", "c").map { MediaItem.Builder().setUri("file:///x/$it").setMediaId(it).build() }, start, 0L)
            player.repeatMode = repeatMode
            player.shuffleModeEnabled = shuffle
            // A fixed shuffled order (b, a, c): a random one put b last in a third of the runs, where repeat one has
            // no next title at all (nextMediaItemIndex -1).
            if (shuffle) player.setShuffleOrder(DefaultShuffleOrder(intArrayOf(1, 0, 2), 0L))
            val next = player.getMediaItemAt(player.nextMediaItemIndex).mediaId
            removeDeletedCurrent(player, start)
            return listOf(player.currentMediaItem?.mediaId, next, player.mediaItemCount.toString())
        } finally {
            player.release()
        }
    }

    @Test
    fun theNextTitleFollowsInEveryRepeatMode() {
        for (mode in listOf(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ONE, Player.REPEAT_MODE_ALL)) {
            val (current, _, count) = afterDelete(mode)
            assertEquals("repeat mode $mode", "c", current)
            assertEquals("2", count)
        }
    }

    @Test
    fun repeatAllWrapsToTheFirstAfterTheLast() {
        assertEquals("a", afterDelete(Player.REPEAT_MODE_ALL, start = 2)[0])
    }

    @Test
    fun shuffleGoesOnWithTheShuffledNext() {
        val (current, next) = afterDelete(Player.REPEAT_MODE_ONE, shuffle = true)
        assertEquals(next, current)
    }
}
