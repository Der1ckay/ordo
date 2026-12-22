/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Clarity (midtone local contrast), texture (fine detail) and dehaze, each -1..1. All three compare a pixel with a
 * blurred copy of the picture; the blurs are computed once on a small grid (at most [LOCAL_CONTRAST_GRID] cells on
 * the long side, about 1 MB a map even for a 200 MP render) and sampled bilinearly, so their reach is a share of the
 * picture and the preview shows what the export will.
 */
data class LocalContrastOperation(val clarity: Float = 0f, val texture: Float = 0f, val dehaze: Float = 0f) : EditOperation {
    override val type = "local_contrast"
    val isIdentity get() = clarity == 0f && texture == 0f && dehaze == 0f

    override fun apply(input: PixelBuffer): PixelBuffer {
        if (isIdentity) return input.copy(pixels = input.pixels.copyOf())
        val maps = LocalContrastMaps(this, ImageSize(input.width, input.height)) { y, row ->
            input.pixels.copyInto(row, 0, y * input.width * 4, (y + 1) * input.width * 4)
        }
        val output = input.pixels.copyOf()
        val pixel = FloatArray(4)
        for (y in 0 until input.height) for (x in 0 until input.width) {
            input.copyPixel(x, y, pixel)
            maps.adjust(x, y, pixel)
            pixel.copyInto(output, (y * input.width + x) * 4)
        }
        return PixelBuffer(input.width, input.height, output)
    }
}

/** Grid size for a picture of [size]: the long side at most [LOCAL_CONTRAST_GRID] cells, never more than the pixels. */
internal fun localContrastGridSize(size: ImageSize): ImageSize {
    val long = max(size.width, size.height)
    if (long <= LOCAL_CONTRAST_GRID) return size
    return ImageSize(
        max(1, ((size.width.toLong() * LOCAL_CONTRAST_GRID + long - 1) / long).toInt()),
        max(1, ((size.height.toLong() * LOCAL_CONTRAST_GRID + long - 1) / long).toInt())
    )
}

/**
 * The blurred maps one [LocalContrastOperation] needs for a picture, built from one pass over its rows ([readRow]
 * fills an RGBA row), and the per-pixel adjustment that samples them. Three maps are kept: a fine and a coarse blur of
 * the square-rooted luminance, and the haze transmission.
 */
internal class LocalContrastMaps(
    private val operation: LocalContrastOperation,
    private val size: ImageSize,
    readRow: (y: Int, row: FloatArray) -> Unit
) {
    private val grid = localContrastGridSize(size)
    private val fine: FloatArray
    private val coarse: FloatArray
    private val transmission: FloatArray?
    private val atmosphere: Float
    private val xScale = grid.width.toDouble() / size.width
    private val yScale = grid.height.toDouble() / size.height

    init {
        val cells = grid.width * grid.height
        val tone = FloatArray(cells)
        val dark = FloatArray(cells)
        val count = IntArray(cells)
        val row = FloatArray(size.width * 4)
        for (y in 0 until size.height) {
            readRow(y, row)
            val cellRow = (y.toLong() * grid.height / size.height).toInt() * grid.width
            for (x in 0 until size.width) {
                val cell = cellRow + (x.toLong() * grid.width / size.width).toInt()
                val red = row[x * 4]; val green = row[x * 4 + 1]; val blue = row[x * 4 + 2]
                tone[cell] += sqrt(linearLuminance(red, green, blue).coerceAtLeast(0f))
                dark[cell] += min(red, min(green, blue))
                count[cell]++
            }
        }
        for (cell in 0 until cells) { tone[cell] /= count[cell]; dark[cell] /= count[cell] }
        fine = blur(tone, FINE_SIGMA)
        coarse = blur(tone, COARSE_SIGMA)
        if (operation.dehaze == 0f) {
            transmission = null
            atmosphere = 1f
        } else {
            // Dark channel prior: haze lifts the darkest channel of every neighbourhood. The haze colour is taken as
            // the brightness of the haziest cells, assumed grey.
            val darkest = blur(minimum(dark, HAZE_RADIUS), HAZE_SIGMA)
            val haziest = darkest.copyOf().also { it.sort() }[((cells - 1) * .99).toInt()]
            var brightest = 0f
            for (cell in 0 until cells) if (darkest[cell] >= haziest) brightest = max(brightest, tone[cell] * tone[cell])
            val light = max(brightest, max(haziest, MIN_ATMOSPHERE))
            atmosphere = light
            transmission = FloatArray(cells) { cell ->
                (1f - HAZE_REMOVAL * (darkest[cell] / light).coerceIn(0f, 1f)).coerceAtLeast(MIN_TRANSMISSION)
            }
        }
    }

    /** Adjusts the RGB of [pixel] at ([x], [y]) in place. */
    fun adjust(x: Int, y: Int, pixel: FloatArray) {
        val gx = (x + .5) * xScale - .5
        val gy = (y + .5) * yScale - .5
        if (operation.clarity != 0f || operation.texture != 0f) {
            val luminance = linearLuminance(pixel[0], pixel[1], pixel[2])
            if (luminance > MIN_LUMINANCE) {
                val tone = sqrt(luminance)
                val base = sample(coarse, gx, gy)
                // Clarity acts on the midtones of the surroundings, so bright skies and deep shadows keep their tone.
                val midtones = 4f * base.coerceIn(0f, 1f) * (1f - base.coerceIn(0f, 1f))
                val shifted = tone +
                    operation.clarity * CLARITY_STRENGTH * midtones * (tone - base).coerceIn(-DETAIL_LIMIT, DETAIL_LIMIT) +
                    operation.texture * TEXTURE_STRENGTH * (tone - sample(fine, gx, gy)).coerceIn(-DETAIL_LIMIT, DETAIL_LIMIT)
                val gain = shifted.coerceAtLeast(0f) / tone
                for (channel in 0..2) pixel[channel] *= gain * gain
            }
        }
        if (operation.dehaze > 0f) {
            // I = J t + A (1 - t), solved for the scene J, with the transmission eased by the strength.
            val t = 1f - operation.dehaze * (1f - sample(transmission!!, gx, gy))
            for (channel in 0..2) pixel[channel] = (pixel[channel] - atmosphere) / t + atmosphere
        } else if (operation.dehaze < 0f) {
            val haze = -operation.dehaze * HAZE_ADDED
            for (channel in 0..2) pixel[channel] += (atmosphere - pixel[channel]) * haze
        }
    }

    private fun sample(map: FloatArray, x: Double, y: Double): Float {
        val cx = x.coerceIn(0.0, grid.width - 1.0); val cy = y.coerceIn(0.0, grid.height - 1.0)
        val x0 = cx.toInt(); val y0 = cy.toInt()
        val x1 = min(x0 + 1, grid.width - 1); val y1 = min(y0 + 1, grid.height - 1)
        val fx = (cx - x0).toFloat(); val fy = (cy - y0).toFloat()
        val top = map[y0 * grid.width + x0] * (1f - fx) + map[y0 * grid.width + x1] * fx
        val bottom = map[y1 * grid.width + x0] * (1f - fx) + map[y1 * grid.width + x1] * fx
        return top * (1f - fy) + bottom * fy
    }

    /** Separable Gaussian with clamped edges; [sigma] in cells of the long side's 512. */
    private fun blur(source: FloatArray, sigma: Float): FloatArray {
        val cellSigma = sigma * max(grid.width, grid.height) / LOCAL_CONTRAST_GRID
        val radius = max(1, (3f * cellSigma).toInt())
        val kernel = FloatArray(2 * radius + 1) { exp(-(it - radius) * (it - radius) / (2f * cellSigma * cellSigma)) }
        val total = kernel.sum()
        for (index in kernel.indices) kernel[index] /= total
        val across = FloatArray(source.size)
        for (y in 0 until grid.height) for (x in 0 until grid.width) {
            var sum = 0f
            for (d in -radius..radius) sum += kernel[d + radius] * source[y * grid.width + (x + d).coerceIn(0, grid.width - 1)]
            across[y * grid.width + x] = sum
        }
        val result = FloatArray(source.size)
        for (y in 0 until grid.height) for (x in 0 until grid.width) {
            var sum = 0f
            for (d in -radius..radius) sum += kernel[d + radius] * across[(y + d).coerceIn(0, grid.height - 1) * grid.width + x]
            result[y * grid.width + x] = sum
        }
        return result
    }

    /** Separable minimum over a square of [radius] cells (of the long side's 512). */
    private fun minimum(source: FloatArray, radius: Int): FloatArray {
        val reach = max(1, radius * max(grid.width, grid.height) / LOCAL_CONTRAST_GRID)
        val across = FloatArray(source.size)
        for (y in 0 until grid.height) for (x in 0 until grid.width) {
            var value = Float.MAX_VALUE
            for (d in -reach..reach) value = min(value, source[y * grid.width + (x + d).coerceIn(0, grid.width - 1)])
            across[y * grid.width + x] = value
        }
        val result = FloatArray(source.size)
        for (y in 0 until grid.height) for (x in 0 until grid.width) {
            var value = Float.MAX_VALUE
            for (d in -reach..reach) value = min(value, across[(y + d).coerceIn(0, grid.height - 1) * grid.width + x])
            result[y * grid.width + x] = value
        }
        return result
    }
}

internal const val LOCAL_CONTRAST_GRID = 512
// Blur reach in cells of a 512-cell long side: texture about 0.3 %, clarity about 1.5 % of the picture.
private const val FINE_SIGMA = 1.5f
private const val COARSE_SIGMA = 8f
private const val CLARITY_STRENGTH = .8f
private const val TEXTURE_STRENGTH = 1f
// Square-rooted luminance difference beyond which detail is not boosted further, so edges do not halo.
private const val DETAIL_LIMIT = .15f
private const val MIN_LUMINANCE = 1e-6f
private const val HAZE_RADIUS = 4
private const val HAZE_SIGMA = 6f
private const val HAZE_REMOVAL = .9f
private const val MIN_TRANSMISSION = .3f
private const val MIN_ATMOSPHERE = .05f
private const val HAZE_ADDED = .5f
