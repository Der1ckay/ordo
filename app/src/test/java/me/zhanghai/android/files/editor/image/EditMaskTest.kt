/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class EditMaskTest {
    @Test
    fun linearGradientHasExactEdgesAndMidpoint() {
        val mask = LinearGradientMask(MaskPoint(0f, .5f), MaskPoint(1f, .5f))
        assertEquals(1f, mask.valueAt(0f, .5f), 0f)
        assertEquals(.5f, mask.valueAt(.5f, .5f), 0f)
        assertEquals(0f, mask.valueAt(1f, .5f), 0f)
    }

    @Test
    fun linearGradientCanBeInverted() {
        val mask = LinearGradientMask(
            MaskPoint(0f, .5f), MaskPoint(1f, .5f), invert = true
        )
        assertEquals(0f, mask.valueAt(0f, .5f), 0f)
        assertEquals(.5f, mask.valueAt(.5f, .5f), .00001f)
        assertEquals(1f, mask.valueAt(1f, .5f), 0f)
    }

    @Test
    fun linearGradientBlendsAThreePixelGolden() {
        val input = PixelBuffer(3, 1, floatArrayOf(
            .25f, .25f, .25f, 1f, .25f, .25f, .25f, 1f, .25f, .25f, .25f, 1f
        ))
        val operation = LocalAdjustmentOperation(
            LinearGradientMask(MaskPoint(1f / 6f, .5f), MaskPoint(5f / 6f, .5f)),
            listOf(ExposureOperation(1f))
        )
        assertArrayEquals(floatArrayOf(
            .5f, .5f, .5f, 1f, .375f, .375f, .375f, 1f, .25f, .25f, .25f, 1f
        ), RecipeRenderer.render(input, EditRecipe(listOf(operation))).pixels, .000001f)
    }

    @Test
    fun radialGradientFeatherAndInvertAreExact() {
        val mask = RadialGradientMask(MaskPoint(.5f, .5f), .5f, .5f, feather = .5f)
        assertEquals(1f, mask.valueAt(.5f, .5f), 0f)
        assertEquals(.5f, mask.valueAt(.875f, .5f), .00001f)
        assertEquals(0f, mask.valueAt(1f, .5f), 0f)
        assertEquals(.5f, mask.copy(invert = true).valueAt(.875f, .5f), .00001f)
        assertEquals(1f, mask.copy(invert = true).valueAt(1f, .5f), 0f)
    }

    @Test
    fun brushStrokeCoverageSoftnessAndEraseFollowStrokeOrder() {
        val paint = BrushStroke(listOf(MaskPoint(.5f, .5f)), .2f, .5f)
        val painted = BrushMask(listOf(paint))
        val preparedPaint = painted.prepare(200, 200)
        assertEquals(1f, preparedPaint.valueAtNormalized(.5f, .5f), 0f)
        assertEquals(.5f, preparedPaint.valueAtNormalized(.575f, .5f), .02f)
        assertEquals(0f, preparedPaint.valueAtNormalized(.61f, .5f), 0f)
        val erased = BrushMask(listOf(
            paint, BrushStroke(listOf(MaskPoint(.5f, .5f)), .1f, 0f, erase = true)
        ))
        val preparedErase = erased.prepare(200, 200)
        assertEquals(0f, preparedErase.valueAtNormalized(.5f, .5f), 0f)
        assertTrue(preparedErase.valueAtNormalized(.58f, .5f) > 0f)
    }

    @Test
    fun rasterizedBrushMatchesExactCoverageForSoftPaintAndErase() {
        val mask = BrushMask(listOf(
            BrushStroke(
                listOf(MaskPoint(.05f, .2f), MaskPoint(.65f, .75f), MaskPoint(.95f, .3f)),
                .32f, .65f
            ),
            BrushStroke(
                listOf(MaskPoint(.35f, .4f), MaskPoint(.7f, .55f)), .13f, .4f, erase = true
            ),
            BrushStroke(listOf(MaskPoint(.22f, .72f)), .18f, 1f)
        ))
        val width = 31
        val height = 19
        val prepared = mask.prepare(width, height)
        for (y in 0 until height) for (x in 0 until width) {
            val expected = exactBrushCoverage(mask, x + .5f, y + .5f, width, height)
            assertEquals(expected, prepared.valueAt(x, y), BRUSH_RASTER_TOLERANCE)
        }
    }

    @Test
    fun brushCoverageWorkIsBoundedByGridCellsThenConstantPerPixel() {
        val mask = BrushMask(listOf(BrushStroke(
            listOf(MaskPoint(0f, .1f), MaskPoint(1f, .9f)), .08f, .75f
        )))
        val width = 4096
        val height = 256
        val prepared = mask.prepare(width, height)
        assertEquals(2048 * 128, prepared.coverageGridCellCount)
        assertEquals(prepared.coverageGridCellCount.toLong(), prepared.coverageEvaluationCount)

        for (y in 0 until height) for (x in 0 until width) prepared.valueAt(x, y)

        assertEquals(prepared.coverageGridCellCount.toLong(), prepared.coverageEvaluationCount)
        assertEquals(width.toLong() * height, prepared.sampleCount)
    }

    @Test
    fun brushInputDistanceUsesThePictureShortSide() {
        assertEquals(.005f, brushPointDistance(
            MaskPoint(.1f, .2f), MaskPoint(.105f, .2f), 100f, 200f
        ), .000001f)
        assertTrue(brushPointDistance(
            MaskPoint(.1f, .2f), MaskPoint(.102f, .2f), 100f, 200f
        ) < MIN_BRUSH_POINT_DISTANCE)
    }

    @Test
    fun activeBrushBudgetCountsEveryOtherMaskInTheRecipe() {
        fun local(points: Int) = LocalAdjustmentOperation(
            BrushMask(listOf(BrushStroke(List(points) { MaskPoint(.5f, .5f) }, .1f, .5f))),
            listOf(ExposureOperation(.1f))
        )
        val operations = listOf(local(30), ContrastOperation(1.1f), local(70))
        assertEquals(MAX_BRUSH_POINTS_TOTAL - 70, remainingBrushPointBudget(operations, 0))
        assertEquals(MAX_BRUSH_POINTS_TOTAL - 30, remainingBrushPointBudget(operations, 2))
    }

    @Test
    fun localMaskRenderingIsIndependentOfTileHeight() {
        val input = PixelBuffer(17, 11, FloatArray(17 * 11 * 4) { index ->
            if (index % 4 == 3) 1f else ((index * 13) % 70) / 100f
        })
        val operation = LocalAdjustmentOperation(
            BrushMask(listOf(BrushStroke(
                listOf(MaskPoint(.1f, .2f), MaskPoint(.9f, .8f)), .25f, .7f
            ))),
            listOf(ExposureOperation(.7f), ContrastOperation(1.2f))
        )
        val recipe = EditRecipe(listOf(operation))
        assertArrayEquals(
            RecipeRenderer.render(input, recipe, tileHeight = 100).pixels,
            RecipeRenderer.render(input, recipe, tileHeight = 2).pixels,
            0f
        )
    }

    @Test
    fun maskCoordinatesUseFrameAfterCropAndRotation() {
        val pixels = FloatArray(8 * 4 * 4) { index -> if (index % 4 == 3) 1f else .25f }
        val recipe = EditRecipe(listOf(
            CropOperation(0f, 0f, .5f, 1f),
            RotateOperation(quarterTurns = 1),
            LocalAdjustmentOperation(
                LinearGradientMask(MaskPoint(0f, .5f), MaskPoint(1f, .5f)),
                listOf(ExposureOperation(1f))
            )
        ))
        val rendered = RecipeRenderer.render(PixelBuffer(8, 4, pixels), recipe)
        assertEquals(4, rendered.width)
        assertEquals(4, rendered.height)
        val left = rendered.pixels[0]
        val right = rendered.pixels[(rendered.width - 1) * 4]
        assertTrue(left > right)
    }

    private fun exactBrushCoverage(
        mask: BrushMask, x: Float, y: Float, width: Int, height: Int
    ): Float {
        val shortSide = min(width, height).toFloat()
        var value = 0f
        mask.strokes.forEach { stroke ->
            val points = stroke.points.map { MaskPoint(it.x * width, it.y * height) }
            var distance = Float.POSITIVE_INFINITY
            if (points.size == 1) {
                distance = hypot(x - points[0].x, y - points[0].y)
            } else for (index in 0 until points.lastIndex) {
                val first = points[index]
                val second = points[index + 1]
                val dx = second.x - first.x
                val dy = second.y - first.y
                val lengthSquared = dx * dx + dy * dy
                val segmentDistance = if (lengthSquared == 0f) {
                    hypot(x - first.x, y - first.y)
                } else {
                    val t = (((x - first.x) * dx + (y - first.y) * dy) / lengthSquared)
                        .coerceIn(0f, 1f)
                    hypot(x - (first.x + t * dx), y - (first.y + t * dy))
                }
                distance = min(distance, segmentDistance)
            }
            val radius = stroke.size * shortSide / 2f
            val inner = radius * (1f - stroke.softness)
            val coverage = when {
                distance <= inner -> 1f
                distance >= radius -> 0f
                stroke.softness == 0f -> 0f
                else -> (radius - distance) / (radius - inner)
            }
            value = if (stroke.erase) value * (1f - coverage) else max(value, coverage)
        }
        return value.coerceIn(0f, 1f)
    }

    private companion object {
        // One 8-bit coverage quantization step, rounded to nearest; small grids need no resampling.
        const val BRUSH_RASTER_TOLERANCE = .002f
    }
}
