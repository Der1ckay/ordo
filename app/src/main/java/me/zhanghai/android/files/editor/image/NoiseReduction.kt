/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Luminance and colour noise reduction, both 0..1. The picture is split into a brightness and two colour-difference
 * channels on square-rooted values (close to how the eye spaces tones, and shot noise becomes about even), and each is
 * averaged over a small neighbourhood with weights that fall off for neighbours that differ a lot, so edges stay.
 * The filter runs across, then down (5 pixels for brightness, 9 for colour), which keeps it bounded and deterministic.
 */
data class NoiseReductionOperation(val luminance: Float = 0f, val color: Float = 0f) : EditOperation {
    override val type = "noise_reduction"
    val isIdentity get() = luminance == 0f && color == 0f

    override fun apply(input: PixelBuffer): PixelBuffer {
        if (isIdentity) return input.copy(pixels = input.pixels.copyOf())
        val reducer = NoiseReducer(this, input.width, input.height) { y, row ->
            input.pixels.copyInto(row, 0, y * input.width * 4, (y + 1) * input.width * 4)
        }
        val output = FloatArray(input.pixels.size)
        val pixel = FloatArray(4)
        for (y in 0 until input.height) for (x in 0 until input.width) {
            reducer.read(x, y, pixel)
            pixel.copyInto(output, (y * input.width + x) * 4)
        }
        return PixelBuffer(input.width, input.height, output)
    }
}

/**
 * The filter behind [NoiseReductionOperation], shared by the buffer path and the renderer. [readRow] fills one RGBA row
 * of the input; the reducer keeps the few rows a pixel needs, already filtered across, so a renderer that walks the
 * picture row by row reads every input row once.
 */
internal class NoiseReducer(
    operation: NoiseReductionOperation,
    private val width: Int,
    private val height: Int,
    private val readRow: (y: Int, row: FloatArray) -> Unit
) {
    private val lumaSigma = operation.luminance * NOISE_LUMA_SIGMA
    private val chromaSigma = operation.color * NOISE_CHROMA_SIGMA
    private val reach = if (chromaSigma > 0f) NOISE_CHROMA_RADIUS else NOISE_LUMA_RADIUS
    // One row more than the neighbourhood is tall: a bilinear reader behind the renderer alternates two centre rows.
    private val cachedRows = 2 * reach + 2
    // Per pixel: brightness, red and blue difference (filtered across), alpha.
    private val rows = Array(cachedRows) { FloatArray(width * 4) }
    private val rowIndex = IntArray(cachedRows) { Int.MIN_VALUE }
    private val input = FloatArray(width * 4)
    private val split = FloatArray(width * 3)

    private fun row(y: Int): FloatArray {
        val slot = y % cachedRows
        if (rowIndex[slot] == y) return rows[slot]
        readRow(y, input)
        for (x in 0 until width) {
            val red = signedSqrt(input[x * 4]); val green = signedSqrt(input[x * 4 + 1]); val blue = signedSqrt(input[x * 4 + 2])
            val luma = LUMA_RED * red + LUMA_GREEN * green + LUMA_BLUE * blue
            split[x * 3] = luma; split[x * 3 + 1] = red - luma; split[x * 3 + 2] = blue - luma
        }
        val row = rows[slot]
        for (x in 0 until width) {
            val luma = split[x * 3]; val cr = split[x * 3 + 1]; val cb = split[x * 3 + 2]
            row[x * 4] = if (lumaSigma > 0f) {
                var sum = 0f; var total = 0f
                for (d in -NOISE_LUMA_RADIUS..NOISE_LUMA_RADIUS) {
                    val n = (x + d).coerceIn(0, width - 1) * 3
                    val weight = (NOISE_LUMA_RADIUS + 1 - abs(d)) * range(split[n] - luma, lumaSigma)
                    sum += split[n] * weight; total += weight
                }
                sum / total
            } else luma
            if (chromaSigma > 0f) {
                var sumR = 0f; var sumB = 0f; var total = 0f
                for (d in -NOISE_CHROMA_RADIUS..NOISE_CHROMA_RADIUS) {
                    val n = (x + d).coerceIn(0, width - 1) * 3
                    val weight = (NOISE_CHROMA_RADIUS + 1 - abs(d)) * range(split[n] - luma, NOISE_EDGE_SIGMA) *
                        range(abs(split[n + 1] - cr) + abs(split[n + 2] - cb), chromaSigma)
                    sumR += split[n + 1] * weight; sumB += split[n + 2] * weight; total += weight
                }
                row[x * 4 + 1] = sumR / total; row[x * 4 + 2] = sumB / total
            } else {
                row[x * 4 + 1] = cr; row[x * 4 + 2] = cb
            }
            row[x * 4 + 3] = input[x * 4 + 3]
        }
        rowIndex[slot] = y
        return row
    }

    fun read(x: Int, y: Int, destination: FloatArray) {
        val centre = row(y)
        val luma = centre[x * 4]; val cr = centre[x * 4 + 1]; val cb = centre[x * 4 + 2]
        var outLuma = luma
        if (lumaSigma > 0f) {
            var sum = 0f; var total = 0f
            for (d in -NOISE_LUMA_RADIUS..NOISE_LUMA_RADIUS) {
                val value = row((y + d).coerceIn(0, height - 1))[x * 4]
                val weight = (NOISE_LUMA_RADIUS + 1 - abs(d)) * range(value - luma, lumaSigma)
                sum += value * weight; total += weight
            }
            outLuma = sum / total
        }
        var outCr = cr; var outCb = cb
        if (chromaSigma > 0f) {
            var sumR = 0f; var sumB = 0f; var total = 0f
            for (d in -NOISE_CHROMA_RADIUS..NOISE_CHROMA_RADIUS) {
                val neighbour = row((y + d).coerceIn(0, height - 1))
                val nr = neighbour[x * 4 + 1]; val nb = neighbour[x * 4 + 2]
                val weight = (NOISE_CHROMA_RADIUS + 1 - abs(d)) * range(neighbour[x * 4] - luma, NOISE_EDGE_SIGMA) *
                    range(abs(nr - cr) + abs(nb - cb), chromaSigma)
                sumR += nr * weight; sumB += nb * weight; total += weight
            }
            outCr = sumR / total; outCb = sumB / total
        }
        val red = outLuma + outCr; val blue = outLuma + outCb
        val green = (outLuma - LUMA_RED * red - LUMA_BLUE * blue) / LUMA_GREEN
        destination[0] = red * abs(red); destination[1] = green * abs(green); destination[2] = blue * abs(blue)
        destination[3] = centre[x * 4 + 3]
    }

    /** 1 for equal values, falling to 0 at [sigma]; the centre always weighs 1, so a sum is never empty. */
    private fun range(difference: Float, sigma: Float): Float {
        val t = difference / sigma
        return (1f - t * t).coerceAtLeast(0f)
    }

    private fun signedSqrt(value: Float) = if (value >= 0f) sqrt(value) else -sqrt(-value)
}

private const val LUMA_RED = .2126f
private const val LUMA_GREEN = .7152f
private const val LUMA_BLUE = .0722f
private const val NOISE_LUMA_RADIUS = 2
private const val NOISE_CHROMA_RADIUS = 4
// Differences, in square-rooted values, that full strength still treats as noise; larger ones count as detail.
private const val NOISE_LUMA_SIGMA = .08f
private const val NOISE_CHROMA_SIGMA = .12f
// Colour is not carried across a brightness step larger than this, so it does not bleed over edges.
private const val NOISE_EDGE_SIGMA = .1f
