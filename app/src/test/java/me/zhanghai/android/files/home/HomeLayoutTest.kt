/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutTest {
    @Test fun homeScrollPadding_barAtBottomReservesItsHeightBelow() {
        assertEquals(24 to 16 + 48 + 100, homeScrollPadding(true, 24, 48, 100, 16))
        assertEquals(24 + 100 to 16 + 48, homeScrollPadding(false, 24, 48, 100, 16))
    }

    @Test fun homeCategoryColumns_phoneIsThree() {
        assertEquals(3, homeCategoryColumns(360))
        assertEquals(3, homeCategoryColumns(599))
    }

    @Test fun homeCategoryColumns_tabletSteps() {
        assertEquals(3, homeCategoryColumns(600))
        assertEquals(4, homeCategoryColumns(839))
        assertEquals(4, homeCategoryColumns(840))
        assertEquals(5, homeCategoryColumns(924))
        assertEquals(6, homeCategoryColumns(1480))
    }

    @Test fun tabletGrids_keepAtLeast148DpForTileContent() {
        for (width in 600..2000) {
            for (columns in listOf(homeCategoryColumns(width), homeRecentColumns(width))) {
                val tileWidth = (width - 2 * 13) / columns - 2 * 8
                assertTrue("$width dp with $columns columns gives $tileWidth dp", tileWidth >= 148)
            }
        }
    }

    @Test fun homeRecentColumns_phoneUnchanged() {
        assertEquals(4, homeRecentColumns(360))
        assertEquals(4, homeRecentColumns(599))
    }

    @Test fun homeRecentColumns_widerShowsMoreColumns() {
        assertEquals(3, homeRecentColumns(600))
        assertEquals(4, homeRecentColumns(840))
        assertEquals(5, homeRecentColumns(924))
        assertEquals(8, homeRecentColumns(1480))
    }

    @Test fun homeRecentNames_useTwoLinesOnlyOnTablets() {
        assertEquals(1, homeRecentNameLines(599))
        assertEquals(2, homeRecentNameLines(600))
    }

    @Test fun homeRecentGridRows_shortLandscapePhoneIsOneRow() {
        // Galaxy S21 at 560 dpi, landscape: about 309 dp tall.
        assertEquals(1, homeRecentGridRows(309))
        assertEquals(1, homeRecentGridRows(479))
        assertEquals(2, homeRecentGridRows(480))
        assertEquals(2, homeRecentGridRows(686))
        assertEquals(2, homeRecentGridRows(800))
    }

    @Test fun homeQuickAccessColumns() {
        assertEquals(3, homeQuickAccessColumns(400))
        assertEquals(5, homeQuickAccessColumns(600))
        assertEquals(8, homeQuickAccessColumns(840))
    }

    @Test fun homeStorageColumns() {
        assertEquals(1, homeStorageColumns(1000, 1))
        assertEquals(1, homeStorageColumns(800, 5))
        assertEquals(2, homeStorageColumns(840, 2))
        assertEquals(2, homeStorageColumns(1200, 3))
    }

    @Test
    fun glassAtTheTopFollowsTheScrolledDistance() {
        assertEquals(0f, homeHeaderGlassAmount(false, 0, 1000, 60f))
        assertEquals(0.5f, homeHeaderGlassAmount(false, 30, 1000, 60f))
        assertEquals(1f, homeHeaderGlassAmount(false, 400, 1000, 60f))
    }

    @Test
    fun glassAtTheBottomFollowsThePageLeftBelow() {
        // Page not scrolled: content lies under the bar, so it is glass from the start.
        assertEquals(1f, homeHeaderGlassAmount(true, 0, 1000, 60f))
        assertEquals(0.5f, homeHeaderGlassAmount(true, 970, 1000, 60f))
        // Scrolled to the end: the last row sits above the bar, the bar is flat.
        assertEquals(0f, homeHeaderGlassAmount(true, 1000, 1000, 60f))
        // A page shorter than the screen never reaches under the bar.
        assertEquals(0f, homeHeaderGlassAmount(true, 0, -200, 60f))
    }
}
