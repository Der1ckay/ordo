/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import kotlin.math.ln
import kotlin.math.pow

data class Histogram(
    val luminance: IntArray,
    val red: IntArray,
    val green: IntArray,
    val blue: IntArray,
    val pixelCount: Int
) {
    val clippedHighlights: Float get() = if (pixelCount == 0) 0f else
        (luminance[254] + luminance[255]).toFloat() / pixelCount
    val clippedShadows: Float get() = if (pixelCount == 0) 0f else
        (luminance[0] + luminance[1]).toFloat() / pixelCount
}

/** Computes display-space RGB and luminance bins, sampling every [step]th packed ARGB pixel. */
fun histogramOf(pixels: IntArray, step: Int): Histogram {
    require(step > 0)
    val luminance = IntArray(256)
    val red = IntArray(256)
    val green = IntArray(256)
    val blue = IntArray(256)
    var count = 0
    for (index in pixels.indices step step) {
        val color = pixels[index]
        val r = color ushr 16 and 0xff
        val g = color ushr 8 and 0xff
        val b = color and 0xff
        // Integer Rec. 709 weights keep binning deterministic and sum to exactly 256.
        val l = (54 * r + 183 * g + 19 * b + 128) ushr 8
        ++luminance[l]
        ++red[r]
        ++green[g]
        ++blue[b]
        ++count
    }
    return Histogram(luminance, red, green, blue, count)
}

/**
 * Conservative automatic light correction based only on the unedited image histogram (#370, reviewed with DeepSeek
 * and Gemini 14.12.2026). A well exposed photo stays almost untouched: every value has a dead zone, the ranges are
 * narrow, and the exposure target moves with the scene, so snow stays bright and a night stays dark.
 */
fun autoAdjust(histogram: Histogram): List<EditOperation> {
    if (histogram.pixelCount == 0) return emptyList()
    fun p(fraction: Float) = percentile(histogram, fraction) / 255f
    // The median, not a mean: in a backlit portrait any mean takes in much of the sky and darkens the face
    // (DeepSeek with Deep Think, 14.12.2026); the scene target below keeps snow and night in character.
    val median = (percentile(histogram, .5f).coerceAtLeast(1) / 255f)
    val meanLinear = if (median <= .04045f) median / 12.92f else ((median + .055f) / 1.055f).pow(2.4f)
    val low15 = percentile(histogram, .15f)
    // High-key (snow, documents) raises the target, low-key (night) lowers it.
    val bright = histogram.luminance.sliceArray(230..255).sum().toFloat() / histogram.pixelCount
    val dark = histogram.luminance.sliceArray(0..12).sum().toFloat() / histogram.pixelCount
    val target = (.18f + .06f * bright - .04f * dark).coerceIn(.14f, .24f)
    var exposure = deadZone((ln(target / meanLinear) / ln(2f)).coerceIn(-.8f, .8f), .2f)
    // Brightening is held back only when a real share of the picture is already near white, not for a few lamps.
    val nearWhite = histogram.luminance.sliceArray(242..255).sum().toFloat() / histogram.pixelCount
    if (nearWhite > .02f && exposure > 0f) exposure = exposure.coerceAtMost(.2f)
    val high995 = p(.995f)
    val black = deadZone(((.015f - p(.005f)) / .15f).coerceIn(-.2f, .2f), .03f)
    val white = deadZone(((.985f - high995) / .15f).coerceIn(-.2f, .2f), .03f)
    val shadows = deadZone(((.12f - low15 / 255f) * .35f).coerceIn(-.15f, .15f), .03f)
    // From the 95th percentile: the 85th of a night shot is mid grey and would "pull back" lights that are not there.
    val highlights = deadZone(((.92f - p(.95f)) * .35f).coerceIn(-.15f, .15f), .03f)
    val span = (p(.98f) - p(.02f)).coerceAtLeast(.25f)
    val contrast = 1f + deadZone((1f + .10f * (.85f / span - 1f)).coerceIn(.94f, 1.06f) - 1f, .02f)
    return listOf(
        ExposureOperation(exposure),
        ToneOperation(highlights = highlights, shadows = shadows, whites = white, blacks = black),
        ContrastOperation(contrast)
    )
}

/** 0 inside ±[width], otherwise [value] moved towards 0 by [width], so a correction fades in instead of jumping. */
internal fun deadZone(value: Float, width: Float): Float =
    if (kotlin.math.abs(value) < width) 0f else value - kotlin.math.sign(value) * width

private fun percentile(histogram: Histogram, fraction: Float): Int {
    val target = (histogram.pixelCount * fraction).toInt().coerceIn(0, histogram.pixelCount - 1)
    var cumulative = 0
    histogram.luminance.forEachIndexed { index, count ->
        cumulative += count
        if (cumulative > target) return index
    }
    return 255
}
