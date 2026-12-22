/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MiniPlayerTest {
    @Test
    fun listLeavesRoomForTheBarOnlyWhileItShows() {
        assertEquals(0, miniPlayerSpace(false, 168, 13, 21))
        assertEquals(168 + 13 + 21, miniPlayerSpace(true, 168, 13, 21))
    }

    @Test
    fun barStandsAboveTheSelectionBarWhileItShows() {
        assertEquals(48, miniPlayerLift(48, 300, false))
        assertEquals(300, miniPlayerLift(48, 300, true))
        // A selection bar not laid out yet (height 0) never sinks the bar below the system bar.
        assertEquals(48, miniPlayerLift(48, 0, true))
    }

    @Test
    fun listAddsOnlyWhatItsPaddingDoesNotHold() {
        assertEquals(0, miniPlayerListExtra(0, 48, 136))
        // The padding already holds the speed dial's band: a bar of 79 over a lift of 48 needs 127, below 136.
        assertEquals(0, miniPlayerListExtra(79, 48, 136))
        assertEquals(40, miniPlayerListExtra(79, 300, 339))
        assertEquals(79 + 300 - 100, miniPlayerListExtra(79, 300, 100))
    }

    @Test
    fun sideInsetsSwapInRightToLeft() {
        assertEquals(24 to 0, miniPlayerSideInsets(24, 0, false))
        assertEquals(0 to 24, miniPlayerSideInsets(24, 0, true))
        assertEquals(10 to 20, miniPlayerSideInsets(20, 10, true))
    }

    @Test
    fun onlyLocalFilesGetTheirCoverReadFromThePath() {
        assertEquals("/storage/emulated/0/Music/a b.mp3", filePath("file:///storage/emulated/0/Music/a%20b.mp3"))
        assertNull(filePath("content://media/external/audio/media/1"))
        assertNull(filePath("sftp://host/a.mp3"))
        assertNull(filePath(null))
    }

    @Test
    fun aLocalCoverIsKeyedByItsPathSoCoilNeverReadsItsDateOnTheMainThread() {
        assertEquals("cover:/storage/emulated/0/Music/a/cover.jpg", coverMemoryKey(java.io.File("/storage/emulated/0/Music/a/cover.jpg")))
        assertEquals("cover:/storage/emulated/0/Music/a/cover.jpg", coverMemoryKey("/storage/emulated/0/Music/a/cover.jpg"))
        assertEquals("cover:/storage/emulated/0/Music/a b.mp3", coverMemoryKey("file:///storage/emulated/0/Music/a%20b.mp3"))
    }

    @Test
    fun embeddedArtAndServerCoversKeepCoilsOwnKey() {
        assertNull(coverMemoryKey(byteArrayOf(1, 2, 3)))
        assertNull(coverMemoryKey("https://server/cover.jpg"))
        assertNull(coverMemoryKey(null))
    }
}
