/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class RecipeRendererTest {
    private val input = PixelBuffer(7, 5, FloatArray(7 * 5 * 4) { index -> ((index * 37) % 101) / 100f })
    private val recipe = EditRecipe(listOf(
        ExposureOperation(0.25f), CropOperation(0.1f, 0f, 0.9f, 1f), RotateOperation(1, 7f, false),
        HslOperation(List(8) { if (it == 2) HslAdjustment(3f, 0.05f, -0.02f) else HslAdjustment() }),
        FlipOperation(vertical = true)
    ))

    @Test
    fun tiledEqualsSingleTile() {
        val single = RecipeRenderer.render(input, recipe, ImageSize(8, 6), tileHeight = 100)
        val tiled = RecipeRenderer.render(input, recipe, ImageSize(8, 6), tileHeight = 2)
        assertEquals(single.width, tiled.width)
        assertEquals(single.height, tiled.height)
        assertArrayEquals(single.pixels, tiled.pixels, 0f)
    }

    @Test
    fun repeatedRenderingIsByteIdentical() {
        val first = RecipeRenderer.deterministicBytes(RecipeRenderer.render(input, recipe, tileHeight = 2))
        val second = RecipeRenderer.deterministicBytes(RecipeRenderer.render(input, recipe, tileHeight = 3))
        assertArrayEquals(first, second)
    }

    @Test
    fun emptyRecipeReturnsSourceUnchanged() {
        val result = RecipeRenderer.render(input, EditRecipe(emptyList()))
        assertEquals(input.width, result.width)
        assertEquals(input.height, result.height)
        assertArrayEquals(input.pixels, result.pixels, 0f)
    }

    @Test
    fun lookupRendererMatchesReferenceOperations() {
        val lookupRecipe = EditRecipe(listOf(
            LevelsOperation(listOf(.05f, .1f, .15f), listOf(.9f, .95f, 1f), listOf(.8f, 1.2f, 1.6f)),
            CurvesOperation(
                master = listOf(CurvePoint(0f, 0f), CurvePoint(.35f, .2f), CurvePoint(1f, 1f)),
                red = listOf(CurvePoint(0f, 0f), CurvePoint(.7f, .8f), CurvePoint(1f, 1f))
            )
        ))
        val reference = lookupRecipe.operations.fold(input) { pixels, operation -> operation.apply(pixels) }
        val lookup = RecipeRenderer.render(input, lookupRecipe)
        // 4096-entry tables use linear interpolation; the bound covers only that float approximation.
        assertArrayEquals(reference.pixels, lookup.pixels, 0.000002f)
    }

    @Test
    fun curveLookupContainsExactReferenceSamples() {
        val points = listOf(CurvePoint(0f, 0f), CurvePoint(.2f, .1f), CurvePoint(.65f, .85f), CurvePoint(1f, 1f))
        val lookup = buildCurveLookup(points)
        lookup.values.forEachIndexed { index, value ->
            val x = lookup.minimum + (lookup.maximum - lookup.minimum) * index / lookup.values.lastIndex
            assertEquals(curveReference(x, points), value, 0f)
        }
    }

    @Test
    fun levelsLookupTracksReferenceAcrossDarkGradient() {
        val gradient = PixelBuffer(8191, 1, FloatArray(8191 * 4).also { pixels ->
            for (index in 0 until 8191) {
                val value = index / 8190f
                pixels[index * 4] = value
                pixels[index * 4 + 1] = value
                pixels[index * 4 + 2] = value
                pixels[index * 4 + 3] = 1f
            }
        })
        val operation = LevelsOperation(gamma = listOf(.5f, 1.25f, 2f))
        val reference = operation.apply(gradient)
        val lookup = RecipeRenderer.render(gradient, EditRecipe(listOf(operation)))
        assertArrayEquals(reference.pixels, lookup.pixels, 0.000002f)
    }

    @Test
    fun preparedHslAndVibranceMatchTheirBufferOperationsExactly() {
        for (operation in listOf(
            HslOperation(List(8) { HslAdjustment(it * 3f - 10f, it * .02f - .07f, .05f - it * .015f) }),
            VibranceSaturationOperation(.4f, -.2f),
            VibranceSaturationOperation()
        )) {
            assertArrayEquals(operation.type, operation.apply(input).pixels,
                RecipeRenderer.render(input, EditRecipe(listOf(operation))).pixels, 0f)
        }
    }

    @Test
    fun healRemovesSyntheticSpotDeterministicallyAcrossTileHeights() {
        val width = 64
        val height = 48
        fun gradient(withSpot: Boolean) = PixelBuffer(width, height, FloatArray(width * height * 4).also { pixels ->
            for (y in 0 until height) for (x in 0 until width) {
                val offset = (y * width + x) * 4
                pixels[offset] = .1f + x / width.toFloat() * .6f
                pixels[offset + 1] = .15f + y / height.toFloat() * .5f
                pixels[offset + 2] = .25f + (x + y) / (width + height).toFloat() * .4f
                pixels[offset + 3] = 1f
                if (withSpot && x in 30..32 && y in 23..25) {
                    pixels[offset] = 1f; pixels[offset + 1] = .02f; pixels[offset + 2] = .02f
                }
            }
        })
        val recipe = EditRecipe(listOf(HealOperation(listOf(BrushStroke(
            listOf(MaskPoint(31.5f / width, 24.5f / height)), .14f, .35f
        )))))
        val singleRows = RecipeRenderer.render(gradient(true), recipe, tileHeight = 1)
        val wideRows = RecipeRenderer.render(gradient(true), recipe, tileHeight = 64)
        val repeated = RecipeRenderer.render(gradient(true), recipe, tileHeight = 7)
        assertArrayEquals(singleRows.pixels, wideRows.pixels, 0f)
        assertArrayEquals(
            RecipeRenderer.deterministicBytes(singleRows),
            RecipeRenderer.deterministicBytes(repeated)
        )
        val clean = gradient(false)
        var squaredError = 0.0
        for (y in 23..25) for (x in 30..32) for (channel in 0..2) {
            val offset = (y * width + x) * 4 + channel
            val difference = singleRows.pixels[offset] - clean.pixels[offset]
            squaredError += difference * difference
        }
        assertTrue(squaredError / 27 < .0005)
    }

    // A PNG with a transparent part (RGB 0, alpha 0 as Android decodes it): healing beside it keeps every alpha value
    // and does not pull the transparent part's black into the opaque picture.
    @Test
    fun healKeepsAlphaAndPullsNoBlackFromATransparentArea() {
        val width = 64
        val height = 48
        val source = PixelBuffer(width, height, FloatArray(width * height * 4).also { pixels ->
            for (y in 0 until height) for (x in 0 until width) {
                val offset = (y * width + x) * 4
                if (x < 20) continue // transparent: all zero
                pixels[offset] = .1f + x / width.toFloat() * .6f
                pixels[offset + 1] = .15f + y / height.toFloat() * .5f
                pixels[offset + 2] = .25f + (x + y) / (width + height).toFloat() * .4f
                pixels[offset + 3] = 1f
                if (x in 40..42 && y in 23..25) { pixels[offset] = 1f; pixels[offset + 1] = .02f; pixels[offset + 2] = .02f }
            }
        })
        val recipe = EditRecipe(listOf(HealOperation(listOf(BrushStroke(
            listOf(MaskPoint(41.5f / width, 24.5f / height)), .14f, .35f
        )))))
        val healed = RecipeRenderer.render(source, recipe)
        for (y in 0 until height) for (x in 0 until width) {
            assertEquals("alpha at $x,$y", source.pixels[(y * width + x) * 4 + 3], healed.pixels[(y * width + x) * 4 + 3], 0f)
        }
        for (y in 23..25) for (x in 40..42) {
            assertTrue("no dark fringe at $x,$y", component(healed, x, y, 0) > .3f)
            assertTrue("spot gone at $x,$y", component(healed, x, y, 1) > .1f)
        }
    }

    @Test
    fun healPreservesSkyGradientWithoutHalo() {
        val width = 160
        val height = 96
        fun sky(withLine: Boolean) = image(width, height) { x, y ->
            if (withLine && x == 80 && y in 20..75) {
                floatArrayOf(.025f, .03f, .035f)
            } else {
                val vertical = y / (height - 1f)
                floatArrayOf(.18f + vertical * .24f, .34f + vertical * .28f, .58f + vertical * .3f)
            }
        }
        val operation = HealOperation(listOf(BrushStroke(
            listOf(MaskPoint(80.5f / width, 20.5f / height), MaskPoint(80.5f / width, 75.5f / height)),
            .04f,
            .35f
        )))
        val clean = sky(false)
        val healed = RecipeRenderer.render(sky(true), EditRecipe(listOf(operation)))
        var maximumError = 0f
        var innerRingError = 0.0
        var innerRingCount = 0
        for (y in 20..75) for (x in 79..81) for (channel in 0..2) {
            maximumError = maxOf(
                maximumError,
                kotlin.math.abs(component(healed, x, y, channel) - component(clean, x, y, channel))
            )
            if (x != 80) {
                innerRingError += kotlin.math.abs(
                    component(healed, x, y, channel) - component(clean, x, y, channel)
                )
                innerRingCount++
            }
        }
        assertTrue("maximum healed-gradient error was $maximumError", maximumError < .02f)
        assertTrue("inner feather formed a halo", innerRingError / innerRingCount < .005)
    }

    @Test
    fun healKeepsCrossedColourBoundaryAndRejectsDistantYellow() {
        val width = 180
        val height = 100
        val damaged = image(width, height) { x, y ->
            when {
                x in 145..165 && y in 8..35 -> floatArrayOf(.8f, .72f, .04f)
                x == 60 && y in 18..82 -> floatArrayOf(.01f, .01f, .01f)
                y < 50 -> floatArrayOf(.12f, .3f, .68f)
                else -> floatArrayOf(.55f, .18f, .1f)
            }
        }
        val operation = HealOperation(listOf(BrushStroke(
            listOf(MaskPoint(60.5f / width, 18.5f / height), MaskPoint(60.5f / width, 82.5f / height)),
            .04f,
            .3f
        )))
        val healed = RecipeRenderer.render(damaged, EditRecipe(listOf(operation)))
        for (y in 20..80) {
            val red = component(healed, 60, y, 0)
            val green = component(healed, 60, y, 1)
            val blue = component(healed, 60, y, 2)
            assertTrue("yellow leaked into healed pixel at y=$y", !(red > .65f && green > .55f && blue < .15f))
        }
        val transition = (35..65).minByOrNull { y ->
            val red = component(healed, 60, y, 0)
            val blue = component(healed, 60, y, 2)
            kotlin.math.abs(red - blue)
        }!!
        assertTrue("boundary moved to y=$transition", transition in 47..52)
        assertTrue(component(healed, 60, 44, 2) > component(healed, 60, 44, 0))
        assertTrue(component(healed, 60, 56, 0) > component(healed, 60, 56, 2))
    }

    @Test
    fun healRetainsVarianceOnDeterministicTexture() {
        val width = 128
        val height = 96
        fun texture(withSpot: Boolean) = image(width, height) { x, y ->
            val hash = ((x * 73856093) xor (y * 19349663)) ushr 8
            val noise = (hash and 1023) / 1023f - .5f
            if (withSpot && x in 62..66 && y in 45..49) {
                floatArrayOf(.9f, .05f, .05f)
            } else {
                floatArrayOf(.38f + noise * .18f, .42f + noise * .15f, .34f + noise * .12f)
            }
        }
        val operation = HealOperation(listOf(BrushStroke(
            listOf(MaskPoint(64.5f / width, 47.5f / height)), .1f, .25f
        )))
        val healed = RecipeRenderer.render(texture(true), EditRecipe(listOf(operation)))
        val healedValues = ArrayList<Float>()
        val surroundingValues = ArrayList<Float>()
        for (y in 0 until height) for (x in 0 until width) {
            val distanceSquared = (x - 64) * (x - 64) + (y - 47) * (y - 47)
            when {
                distanceSquared <= 9 -> healedValues += component(healed, x, y, 1)
                distanceSquared in 64..196 -> surroundingValues += component(healed, x, y, 1)
            }
        }
        val ratio = variance(healedValues) / variance(surroundingValues)
        assertTrue("healed texture variance ratio was $ratio", ratio in .35..2.5)
    }

    private fun image(width: Int, height: Int, colour: (Int, Int) -> FloatArray): PixelBuffer =
        PixelBuffer(width, height, FloatArray(width * height * 4).also { pixels ->
            for (y in 0 until height) for (x in 0 until width) {
                val value = colour(x, y)
                val offset = (y * width + x) * 4
                for (channel in 0..2) pixels[offset + channel] = value[channel]
                pixels[offset + 3] = 1f
            }
        })

    private fun component(buffer: PixelBuffer, x: Int, y: Int, channel: Int) =
        buffer.pixels[(y * buffer.width + x) * 4 + channel]

    private fun variance(values: List<Float>): Double {
        val mean = values.sumOf { it.toDouble() } / values.size
        return values.sumOf { value ->
            val difference = value - mean
            difference * difference
        } / values.size
    }

    @Test
    fun healAcrossAnEdgeKeepsBothSurfaces() {
        // Blue sky over an orange roof with a dark mast across the edge; the picture is too narrow for any shifted
        // source to fit, so the fill must come from the ring, and it must not blur the two surfaces together.
        val width = 60; val height = 80
        val sky = floatArrayOf(.2f, .4f, .9f); val roof = floatArrayOf(.8f, .3f, .1f)
        val pixels = FloatArray(width * height * 4)
        for (y in 0 until height) for (x in 0 until width) {
            val offset = (y * width + x) * 4
            val colour = if (y < 40) sky else roof
            val mast = x in 29..31 && y in 20..60
            for (channel in 0..2) pixels[offset + channel] = if (mast) .05f else colour[channel]
            pixels[offset + 3] = 1f
        }
        val recipe = EditRecipe(listOf(HealOperation(listOf(BrushStroke(
            listOf(MaskPoint(30.5f / width, 25.5f / height), MaskPoint(30.5f / width, 55.5f / height)), .5f, .5f
        )))))
        val healed = RecipeRenderer.render(PixelBuffer(width, height, pixels), recipe)
        fun distance(x: Int, y: Int, colour: FloatArray): Float {
            val offset = (y * width + x) * 4
            return (0..2).sumOf { abs(healed.pixels[offset + it] - colour[it]).toDouble() }.toFloat()
        }
        for (y in 25..34) assertTrue("sky at y=$y: ${distance(30, y, sky)}", distance(30, y, sky) < .15f)
        for (y in 46..55) assertTrue("roof at y=$y: ${distance(30, y, roof)}", distance(30, y, roof) < .15f)
    }
}
