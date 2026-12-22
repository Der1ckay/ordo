/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import kotlin.math.pow

/** Row-major, unpremultiplied, linear-light RGBA pixels. */
data class PixelBuffer(val width: Int, val height: Int, val pixels: FloatArray) {
    init {
        require(width > 0 && height > 0)
        require(pixels.size == width * height * 4)
    }

    fun copyPixel(x: Int, y: Int, destination: FloatArray, offset: Int = 0) {
        pixels.copyInto(destination, offset, (y * width + x) * 4, (y * width + x) * 4 + 4)
    }

    fun mapRgb(transform: (Float, Float, Float) -> FloatArray): PixelBuffer {
        val result = pixels.copyOf()
        for (index in result.indices step 4) {
            val rgb = transform(result[index], result[index + 1], result[index + 2])
            result[index] = rgb[0]
            result[index + 1] = rgb[1]
            result[index + 2] = rgb[2]
        }
        return PixelBuffer(width, height, result)
    }
}

internal fun linearToSrgb(value: Float): Float {
    val value = value.coerceAtLeast(0f)
    return if (value <= 0.0031308f) 12.92f * value else 1.055f * value.pow(1f / 2.4f) - 0.055f
}

internal fun srgbToLinear(value: Float): Float {
    val value = value.coerceAtLeast(0f)
    return if (value <= 0.04045f) value / 12.92f else ((value + 0.055f) / 1.055f).pow(2.4f)
}

/** Linear value of an 8-bit sRGB component; the table replaces a pow() per channel on every source pixel. */
internal fun srgbByteToLinear(byte: Int): Float = SRGB_BYTE_TO_LINEAR[byte]

/** 8-bit sRGB component of a linear value, rounded; a table with interpolation replaces a pow() per channel. */
internal fun linearToSrgbByte(value: Float): Int {
    val position = value.coerceIn(0f, 1f) * (LINEAR_TO_SRGB_STEPS - 1)
    val index = position.toInt()
    val fraction = position - index
    val srgb = if (index >= LINEAR_TO_SRGB_STEPS - 1) LINEAR_TO_SRGB[LINEAR_TO_SRGB_STEPS - 1]
        else LINEAR_TO_SRGB[index] + (LINEAR_TO_SRGB[index + 1] - LINEAR_TO_SRGB[index]) * fraction
    return (srgb * 255f + .5f).toInt()
}

private val SRGB_BYTE_TO_LINEAR = FloatArray(256) { srgbToLinear(it / 255f) }
private const val LINEAR_TO_SRGB_STEPS = 4096
private val LINEAR_TO_SRGB = FloatArray(LINEAR_TO_SRGB_STEPS) { linearToSrgb(it / (LINEAR_TO_SRGB_STEPS - 1f)) }
