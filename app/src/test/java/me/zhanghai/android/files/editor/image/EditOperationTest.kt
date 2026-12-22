/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class EditOperationTest {
    private val pixel = PixelBuffer(1, 1, floatArrayOf(0.25f, 0.5f, 0.75f, 0.4f))

    @Test
    fun identityColorParametersLeavePixelUnchanged() {
        val identities = listOf(
            ExposureOperation(0f), ContrastOperation(1f), WhiteBalanceOperation(), LevelsOperation(),
            CurvesOperation(), HslOperation(), VibranceSaturationOperation()
        )
        identities.forEach { assertArrayEquals(it.type, pixel.pixels, it.apply(pixel).pixels, 0.000001f) }
    }

    @Test
    fun identityGeometryParametersLeavePixelsUnchanged() {
        val input = PixelBuffer(2, 1, floatArrayOf(1f, 0f, 0f, 1f, 0f, 1f, 0f, 1f))
        listOf(CropOperation(0f, 0f, 1f, 1f), RotateOperation(), FlipOperation()).forEach {
            assertArrayEquals(it.type, input.pixels, it.apply(input).pixels, 0f)
        }
    }

    @Test
    fun exposureOneEvDoublesLinearRgbAndKeepsAlpha() {
        assertArrayEquals(floatArrayOf(0.5f, 1f, 1.5f, 0.4f), ExposureOperation(1f).apply(pixel).pixels, 0f)
    }

    @Test
    fun levelsAndCurvesUseKnownMappings() {
        val levels = LevelsOperation(List(3) { 0.25f }, List(3) { 0.75f }, List(3) { 1f }).apply(pixel)
        assertArrayEquals(floatArrayOf(0f, 0.5f, 1f, 0.4f), levels.pixels, 0.000001f)
        val identityWithMiddle = CurvesOperation(master = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.5f), CurvePoint(1f, 1f))).apply(pixel)
        assertArrayEquals(pixel.pixels, identityWithMiddle.pixels, 0.000001f)
    }

    @Test
    fun contrastWhiteBalanceAndSaturationUseKnownMappings() {
        assertArrayEquals(floatArrayOf(0.32f, 0.82f, 1.32f, 0.4f), ContrastOperation(2f).apply(pixel).pixels, 0.000001f)
        assertArrayEquals(floatArrayOf(0.5f, 0.5f, 0.375f, 0.4f), WhiteBalanceOperation(1f, 0f).apply(pixel).pixels, 0.000001f)
        val gray = srgbToLinear(0.5f)
        assertArrayEquals(floatArrayOf(gray, gray, gray, 1f), VibranceSaturationOperation(saturation = -1f).apply(PixelBuffer(1, 1, floatArrayOf(1f, 0f, 0f, 1f))).pixels, 0.00001f)
    }

    @Test
    fun hslCanMovePureRedToPureGreen() {
        val ranges = MutableList(8) { HslAdjustment() }
        ranges[0] = HslAdjustment(hueDegrees = 120f)
        val result = HslOperation(ranges).apply(PixelBuffer(1, 1, floatArrayOf(1f, 0f, 0f, 1f)))
        assertArrayEquals(floatArrayOf(0f, 1f, 0f, 1f), result.pixels, 0.00001f)
    }

    @Test
    fun cropRotateAndFlipHaveExactGeometry() {
        fun image(width: Int, height: Int) = PixelBuffer(width, height, FloatArray(width * height * 4).also { pixels ->
            for (index in 0 until width * height) { pixels[index * 4] = index.toFloat(); pixels[index * 4 + 3] = 1f }
        })
        val cropped = CropOperation(0.5f, 0f, 1f, 1f).apply(image(4, 2))
        assertEquals(ImageSize(2, 2), ImageSize(cropped.width, cropped.height))
        assertArrayEquals(floatArrayOf(2f, 3f, 6f, 7f), red(cropped), 0f)

        val rotated = RotateOperation(quarterTurns = 1).apply(image(2, 3))
        assertEquals(ImageSize(3, 2), ImageSize(rotated.width, rotated.height))
        assertArrayEquals(floatArrayOf(4f, 2f, 0f, 5f, 3f, 1f), red(rotated), 0f)

        val flipped = FlipOperation(horizontal = true).apply(image(3, 1))
        assertArrayEquals(floatArrayOf(2f, 1f, 0f), red(flipped), 0f)

        val free = RotateOperation(angleDegrees = 45f, cropToFit = true).apply(image(3, 3))
        assertEquals(ImageSize(2, 2), ImageSize(free.width, free.height))
    }

    private fun red(buffer: PixelBuffer) = FloatArray(buffer.width * buffer.height) { buffer.pixels[it * 4] }

    @Test
    fun srgbTablesMatchTheFormulas() {
        for (byte in 0..255) {
            assertEquals(srgbToLinear(byte / 255f), srgbByteToLinear(byte), 0f)
            assertEquals(byte, linearToSrgbByte(srgbByteToLinear(byte)))
        }
        var value = 0f
        while (value <= 1f) {
            assertEquals((linearToSrgb(value) * 255f + .5f).toInt().toFloat(), linearToSrgbByte(value).toFloat(), 1f)
            value += .0007f
        }
    }
}
