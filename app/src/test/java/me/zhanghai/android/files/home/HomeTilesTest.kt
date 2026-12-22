/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeTilesTest {
    @Test
    fun keysAreTheCategoriesThenAppsAndTrash() {
        assertEquals(HomeCategory.entries.map { it.name } + listOf("APPS", "TRASH"), HomeTiles.KEYS)
    }

    @Test
    fun hidingIsFineWhileOneTileStays() {
        assertTrue(HomeTiles.canHide(emptySet()))
        assertTrue(HomeTiles.canHide(setOf("VIDEOS", "AUDIO", "APKS", "ARCHIVES", "APPS", "TRASH")))
        assertTrue(HomeTiles.canHide((HomeTiles.KEYS - "TRASH").toSet()))
    }

    @Test
    fun theLastTileCannotBeHidden() {
        assertFalse(HomeTiles.canHide(HomeTiles.KEYS.toSet()))
        // A stale key from an older version hides nothing, so it cannot keep a tile "visible" either.
        assertFalse(HomeTiles.canHide(HomeTiles.KEYS.toSet() + "OLD"))
    }
}
