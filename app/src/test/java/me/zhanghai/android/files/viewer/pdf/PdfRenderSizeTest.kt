/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfRenderSizeTest {
    @Test
    fun anOrdinaryPageKeepsTheTargetWidthAndItsAspect() {
        // A4 in points at twice a 1080 px screen.
        assertEquals(2160 to 3056, pdfRenderSize(595, 842, 2160))
    }

    @Test
    fun aVeryTallPageStaysUnderThePixelBudgetAndKeepsItsAspect() {
        // 1:20 drawing: 2160 x 43200 would be 373 MB as ARGB_8888.
        val (width, height) = pdfRenderSize(100, 2000, 2160)
        assertTrue(width.toLong() * height <= 16_000_000L)
        assertEquals(20.0, height.toDouble() / width, 0.1)
    }

    @Test
    fun degeneratePagesNeverGiveAZeroSizedBitmap() {
        val (width, height) = pdfRenderSize(0, 0, 2160)
        assertTrue(width >= 1 && height >= 1)
        assertEquals(1 to 1, pdfRenderSize(10_000, 1, 1))
    }

    @Test
    fun anUprightPageInLandscapeIsRenderedForTheWidthItIsShownAt() {
        // A4 on the A15: upright it fills the 1080 px width; in landscape it fits the 1080 px height, 763 px wide.
        assertEquals(1080, pdfFitWidth(595, 842, 1080, 2340))
        assertEquals(763, pdfFitWidth(595, 842, 2340, 1080))
        val (width, height) = pdfRenderSize(595, 842, 2 * pdfFitWidth(595, 842, 2340, 1080))
        assertTrue(width.toLong() * height < 4_000_000L)
    }

    @Test
    fun aWidePageInLandscapeFillsTheWidthItCan() {
        assertEquals(1528, pdfFitWidth(842, 595, 2340, 1080))
        assertEquals(1, pdfFitWidth(0, 0, 0, 0))
    }
}
