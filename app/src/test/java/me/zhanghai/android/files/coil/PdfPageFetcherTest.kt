/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.coil

import org.junit.Assert.assertEquals
import org.junit.Test

class PdfPageFetcherTest {
    @Test
    fun hugePageIsCappedOnItsLongEdge() {
        // A 14400 x 14400 pt page at Size.ORIGINAL would be an ~800 MB bitmap.
        assertEquals(4096.0 / 14400, PdfPageFetcher.renderScale(1.0, false, 14400, 14400), 1e-9)
        assertEquals(4096.0 / 20000, PdfPageFetcher.renderScale(1.0, true, 300, 20000), 1e-9)
    }

    @Test
    fun upscalingIsCappedToo() {
        assertEquals(4096.0 / 842, PdfPageFetcher.renderScale(10.0, false, 595, 842), 1e-9)
    }

    @Test
    fun normalPagesKeepTheirScale() {
        assertEquals(1.0, PdfPageFetcher.renderScale(1.0, false, 595, 842), 1e-9)
        assertEquals(0.5, PdfPageFetcher.renderScale(0.5, true, 595, 842), 1e-9)
        assertEquals(1.0, PdfPageFetcher.renderScale(2.0, true, 595, 842), 1e-9)
    }
}
