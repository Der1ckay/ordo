/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistogramTest {
    @Test fun histogramBinsChannelsLuminanceAndHonoursStep() {
        val pixels = intArrayOf(
            0xff000000.toInt(), 0xffffffff.toInt(), 0xffff0000.toInt(), 0xff00ff00.toInt()
        )
        val histogram = histogramOf(pixels, 2)
        assertEquals(2, histogram.pixelCount)
        assertEquals(1, histogram.red[0])
        assertEquals(1, histogram.red[255])
        assertEquals(2, histogram.green[0])
        assertEquals(1, histogram.luminance[0])
        assertEquals(1, histogram.luminance[54])
        assertEquals(.5f, histogram.clippedShadows, 0f)
        assertEquals(0f, histogram.clippedHighlights, 0f)
    }

    @Test fun darkImageGetsPositiveExposure() {
        assertTrue(exposureForGrey(32) > 0f)
    }

    @Test fun lightImageGetsNegativeExposure() {
        assertTrue(exposureForGrey(220) < 0f)
    }

    @Test fun balancedImageNeedsAlmostNoExposure() {
        assertEquals(0f, exposureForGrey(118), .03f)
    }

    @Test fun automaticValuesStayConservativeAndWithinRecipeBounds() {
        for (grey in listOf(0, 1, 16, 128, 254, 255)) {
            val operations = autoAdjust(histogramOf(IntArray(10_000) { greyColor(grey) }, 1))
            val exposure = operations.filterIsInstance<ExposureOperation>().single()
            val tone = operations.filterIsInstance<ToneOperation>().single()
            val contrast = operations.filterIsInstance<ContrastOperation>().single()
            assertTrue(exposure.ev in -.61f .. .61f)
            assertTrue(tone.highlights in -.13f .. .13f)
            assertTrue(tone.shadows in -.13f .. .13f)
            assertTrue(tone.whites in -.18f .. .18f)
            assertTrue(tone.blacks in -.18f .. .18f)
            assertTrue(contrast.factor in .95f..1.05f)
        }
    }

    // A well spread photo (every tone equally often) is left alone: the dead zones swallow the small offsets.
    @Test fun evenlySpreadImageStaysUntouched() {
        val operations = autoAdjust(histogramOf(IntArray(256 * 40) { greyColor(it % 256) }, 1))
        assertEquals(0f, operations.filterIsInstance<ExposureOperation>().single().ev, .1f)
        assertEquals(1f, operations.filterIsInstance<ContrastOperation>().single().factor, .001f)
    }

    // Snow: mostly near white with a few dark trees. The first Auto pulled this to -1.5 EV (grey snow); now at most -0.6.
    @Test fun snowStaysBright() {
        val snow = IntArray(10_000) { if (it % 10 == 0) greyColor(40) else greyColor(235) }
        val snowEv = autoAdjust(histogramOf(snow, 1)).filterIsInstance<ExposureOperation>().single().ev
        assertTrue(snowEv >= -.61f)
    }

    // Backlit portrait: 40 % sky near white, 40 % face in shadow. Auto must not darken the face further.
    @Test fun backlitPortraitIsNotDarkened() {
        val pixels = IntArray(10_000) { when (it % 5) { 0, 1 -> greyColor(245); 2 -> greyColor(128); else -> greyColor(60) } }
        val ev = autoAdjust(histogramOf(pixels, 1)).filterIsInstance<ExposureOperation>().single().ev
        assertTrue(ev >= 0f)
    }

    @Test fun deadZoneFadesIn() {
        assertEquals(0f, deadZone(.1f, .2f), 0f)
        assertEquals(.1f, deadZone(.3f, .2f), 1e-6f)
        assertEquals(-.1f, deadZone(-.3f, .2f), 1e-6f)
    }

    private fun exposureForGrey(value: Int) = autoAdjust(
        histogramOf(IntArray(1_000) { greyColor(value) }, 1)
    ).filterIsInstance<ExposureOperation>().single().ev

    private fun greyColor(value: Int) =
        0xff000000.toInt() or (value shl 16) or (value shl 8) or value
}
