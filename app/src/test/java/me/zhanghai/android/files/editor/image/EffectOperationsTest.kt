/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class EffectOperationsTest {
    private fun grey(linear: Float) = PixelBuffer(1, 1, floatArrayOf(linear, linear, linear, 1f))
    private fun luminance(buffer: PixelBuffer) = linearLuminance(buffer.pixels[0], buffer.pixels[1], buffer.pixels[2])

    @Test
    fun neutralValuesLeavePixelsUnchanged() {
        val input = PixelBuffer(3, 3, FloatArray(36) { (it % 11) / 10f })
        listOf(ToneOperation(), VignetteOperation(0f), GrainOperation(0f), SharpenOperation(0f)).forEach {
            assertArrayEquals(it.type, input.pixels, it.apply(input).pixels, 0f)
        }
    }

    @Test
    fun shadowsAndHighlightsLeaveBlackAndWhiteAloneAndActOnTheirBands() {
        val dark = srgbToLinear(.25f)
        val bright = srgbToLinear(.75f)
        val lifted = ToneOperation(shadows = 1f)
        assertArrayEquals(grey(0f).pixels, lifted.apply(grey(0f)).pixels, 0f)
        assertArrayEquals(grey(1f).pixels, lifted.apply(grey(1f)).pixels, 0.000001f)
        val darkGain = luminance(lifted.apply(grey(dark))) / dark
        val brightGain = luminance(lifted.apply(grey(bright))) / bright
        assertTrue("shadows lift the dark band more: $darkGain vs $brightGain", darkGain > 1.3f && darkGain > brightGain)
        val compressed = ToneOperation(highlights = -1f)
        assertArrayEquals(grey(1f).pixels, compressed.apply(grey(1f)).pixels, 0.000001f)
        assertTrue(luminance(compressed.apply(grey(bright))) < bright * .8f)
        assertTrue(luminance(compressed.apply(grey(dark))) > dark * .95f)
    }

    @Test
    fun blacksAndWhitesMoveTheEndPointsNeutrally() {
        val liftedBlack = ToneOperation(blacks = 1f).apply(PixelBuffer(1, 1, floatArrayOf(0.0005f, 0f, 0f, 1f))).pixels
        assertTrue("black is lifted", liftedBlack[1] > 0.005f)
        // A neutral offset: the red excess stays exactly the source difference instead of being amplified.
        assertEquals(0.0005f, liftedBlack[0] - liftedBlack[1], 0.0000001f)
        val pulledWhite = ToneOperation(whites = -1f).apply(grey(1f))
        assertTrue(luminance(pulledWhite) < .8f)
        assertArrayEquals(grey(0f).pixels, ToneOperation(whites = -1f).apply(grey(0f)).pixels, 0.000001f)
        // Values above 1 keep their headroom instead of being squashed to the table edge.
        val hdr = ToneOperation(whites = 1f, shadows = 1f).apply(grey(2f))
        assertArrayEquals(grey(2f).pixels, hdr.pixels, 0.000001f)
    }

    @Test
    fun toneLookupMatchesTheDirectFormula() {
        val input = PixelBuffer(9, 7, FloatArray(9 * 7 * 4) { index -> if (index % 4 == 3) 1f else ((index * 53) % 97) / 96f * 1.2f })
        val tone = ToneOperation(highlights = -.6f, shadows = .4f, whites = .3f, blacks = -.2f)
        val reference = tone.apply(input)
        val rendered = RecipeRenderer.render(input, EditRecipe(listOf(tone)))
        // 4096-entry tables are interpolated; the bound covers that approximation only.
        assertArrayEquals(reference.pixels, rendered.pixels, 0.0005f)
    }

    @Test
    fun vignetteDarkensCornersButNotTheCentre() {
        val flat = PixelBuffer(21, 15, FloatArray(21 * 15 * 4) { .5f })
        val result = VignetteOperation(-1f).apply(flat)
        val centre = result.pixels[((7 * 21) + 10) * 4]
        val corner = result.pixels[0]
        assertEquals(.5f, centre, 0.000001f)
        assertTrue("corner darker: $corner", corner < .2f)
        assertEquals(result.pixels[0], result.pixels[(20) * 4], 0.000001f)
        assertTrue(VignetteOperation(1f).apply(flat).pixels[0] > .9f)
    }

    @Test
    fun grainIsDeterministicZeroMeanAndAbsentInBlackAndWhite() {
        val mid = PixelBuffer(64, 64, FloatArray(64 * 64 * 4) { if (it % 4 == 3) 1f else .18f })
        val first = GrainOperation(1f).apply(mid)
        val second = GrainOperation(1f).apply(mid)
        assertArrayEquals(first.pixels, second.pixels, 0f)
        val deviations = first.pixels.filterIndexed { index, _ -> index % 4 == 0 }.map { it - .18f }
        assertTrue(deviations.any { it > .01f } && deviations.any { it < -.01f })
        assertEquals(0f, deviations.average().toFloat(), .005f)
        // Grey stays grey: the same offset lands on all three channels.
        assertEquals(first.pixels[0], first.pixels[1], 0f)
        assertArrayEquals(grey(0f).pixels, GrainOperation(1f).apply(grey(0f)).pixels, 0f)
        assertArrayEquals(grey(1f).pixels, GrainOperation(1f).apply(grey(1f)).pixels, 0f)
    }

    @Test
    fun sharpenIncreasesAnEdgeAndLeavesFlatAreasAndAlpha() {
        val pixels = FloatArray(6 * 3 * 4) { index -> if (index % 4 == 3) .7f else if ((index / 4) % 6 < 3) .2f else .8f }
        val result = SharpenOperation(1f).apply(PixelBuffer(6, 3, pixels))
        val leftFlat = result.pixels[(1 * 6 + 0) * 4]
        val leftEdge = result.pixels[(1 * 6 + 2) * 4]
        val rightEdge = result.pixels[(1 * 6 + 3) * 4]
        assertEquals(.2f, leftFlat, 0.000001f)
        assertTrue("dark side of the edge gets darker: $leftEdge", leftEdge < .2f)
        assertTrue("bright side gets brighter: $rightEdge", rightEdge > .8f)
        assertEquals(.7f, result.pixels[3], 0f)
    }

    @Test
    fun rendererMatchesTheBufferPathTileIndependently() {
        val input = PixelBuffer(13, 9, FloatArray(13 * 9 * 4) { index -> if (index % 4 == 3) 1f else ((index * 29) % 83) / 82f })
        val recipe = EditRecipe(listOf(SharpenOperation(.7f), VignetteOperation(-.5f, .4f, .6f), GrainOperation(.5f, 2f)))
        val reference = recipe.operations.fold(input) { pixels, operation -> operation.apply(pixels) }
        val single = RecipeRenderer.render(input, recipe, tileHeight = 100)
        val tiled = RecipeRenderer.render(input, recipe, tileHeight = 2)
        assertArrayEquals(reference.pixels, single.pixels, 0f)
        assertArrayEquals(single.pixels, tiled.pixels, 0f)
    }

    @Test
    fun recipeRoundTripsAndRefusesValuesOutOfRange() {
        val recipe = EditRecipe(listOf(
            ToneOperation(.1f, -.2f, .3f, -.4f), VignetteOperation(-.5f, .4f, .6f), GrainOperation(.3f, 2f), SharpenOperation(.25f)
        ))
        val json = recipe.toJson()
        assertEquals(recipe, EditRecipe.parse(json).recipe)
        assertEquals(json, EditRecipe.parse(json).recipe.toJson())
        assertThrows(IllegalArgumentException::class.java) {
            EditRecipe.parse("""{"version":1,"operations":[{"type":"sharpen","amount":0.5},{"type":"sharpen","amount":0.5}]}""")
        }
        listOf(
            """{"type":"tone","highlights":1.5,"shadows":0,"whites":0,"blacks":0}""",
            """{"type":"vignette","amount":0.5,"midpoint":2,"feather":0.5}""",
            """{"type":"grain","amount":0.5,"size":0.5}""",
            """{"type":"sharpen","amount":-1}"""
        ).forEach { operation ->
            assertThrows(operation, IllegalArgumentException::class.java) {
                EditRecipe.parse("""{"version":1,"operations":[$operation]}""")
            }
        }
    }

    @Test
    fun sharpenReadsEachUpstreamPixelOnce() {
        var reads = 0
        val source = object : LinearPixelSource {
            override val size = ImageSize(9, 7)
            override fun read(x: Int, y: Int, destination: FloatArray) {
                reads++
                destination.fill(((x * 7 + y * 3) % 10) / 10f); destination[3] = 1f
            }
        }
        RecipeRenderer.renderTo(source, EditRecipe(listOf(ExposureOperation(.3f), SharpenOperation(1f))), tileHeight = 2) { _, _, _ -> }
        assertEquals(9 * 7, reads)
    }

    @Test
    fun sharpenDefaultsAreTheOriginalThreeByThreeMask() {
        val input = PixelBuffer(5, 4, FloatArray(5 * 4 * 4) { index -> if (index % 4 == 3) 1f else ((index * 37) % 23) / 22f })
        val result = SharpenOperation(.6f).apply(input)
        // The formula from before radius and masking existed, written out: centre plus (centre - 3×3 mean) × strength.
        for (y in 0 until 4) for (x in 0 until 5) for (channel in 0..2) {
            var sum = 0f
            for (dy in -1..1) for (dx in -1..1) sum += input.pixels[((y + dy).coerceIn(0, 3) * 5 + (x + dx).coerceIn(0, 4)) * 4 + channel]
            val centre = input.pixels[(y * 5 + x) * 4 + channel]
            val strength = .6f * SHARPEN_STRENGTH
            assertEquals(centre + (centre - sum / 9f) * strength, result.pixels[(y * 5 + x) * 4 + channel], 0f)
        }
    }

    @Test
    fun sharpenRadiusReachesFurtherFromTheEdge() {
        val pixels = FloatArray(10 * 3 * 4) { index -> if (index % 4 == 3) 1f else if ((index / 4) % 10 < 5) .2f else .8f }
        val input = PixelBuffer(10, 3, pixels)
        // Two pixels from the edge: outside the 3×3 box, inside a radius of two.
        assertEquals(.2f, SharpenOperation(1f).apply(input).pixels[(10 + 3) * 4], 1e-6f)
        assertTrue(SharpenOperation(1f, radius = 2f).apply(input).pixels[(10 + 3) * 4] < .2f)
        // A fractional radius lies between its neighbours.
        val half = SharpenOperation(1f, radius = 1.5f).apply(input).pixels[(10 + 3) * 4]
        assertTrue("1.5 between 1 and 2: $half", half < .2f && half > SharpenOperation(1f, radius = 2f).apply(input).pixels[(10 + 3) * 4])
    }

    @Test
    fun sharpenMaskingSparesFineNoiseButNotEdges() {
        val width = 16
        val pixels = FloatArray(width * 8 * 4) { index ->
            val x = (index / 4) % width; val y = index / 4 / width
            if (index % 4 == 3) 1f else (if (x < 8) .3f else .7f) + grainNoise(x, y) * .004f
        }
        val input = PixelBuffer(width, 8, pixels)
        val plain = SharpenOperation(1f).apply(input)
        val masked = SharpenOperation(1f, masking = 1f).apply(input)
        fun change(buffer: PixelBuffer, x: Int, y: Int) = abs(buffer.pixels[(y * width + x) * 4] - input.pixels[(y * width + x) * 4])
        // Inside the flat halves the masked result moves far less than the plain one.
        val plainNoise = (2..5).sumOf { change(plain, it, 4).toDouble() }
        val maskedNoise = (2..5).sumOf { change(masked, it, 4).toDouble() }
        assertTrue("noise $maskedNoise vs $plainNoise", maskedNoise < plainNoise * .2)
        // At the edge both sharpen by about the same.
        assertEquals(change(plain, 7, 4), change(masked, 7, 4), change(plain, 7, 4) * .05f)
    }

    @Test
    fun sharpenWithRadiusAndMaskingRendersTileIndependentlyAndReadsOnce() {
        val input = PixelBuffer(13, 9, FloatArray(13 * 9 * 4) { index -> if (index % 4 == 3) 1f else ((index * 29) % 83) / 82f })
        val recipe = EditRecipe(listOf(SharpenOperation(.7f, 2.5f, .4f)))
        val reference = recipe.operations.single().apply(input)
        assertArrayEquals(reference.pixels, RecipeRenderer.render(input, recipe, tileHeight = 100).pixels, 0f)
        assertArrayEquals(reference.pixels, RecipeRenderer.render(input, recipe, tileHeight = 3).pixels, 0f)
        var reads = 0
        val source = object : LinearPixelSource {
            override val size = ImageSize(9, 7)
            override fun read(x: Int, y: Int, destination: FloatArray) { reads++; input.copyPixel(x, y, destination) }
        }
        RecipeRenderer.renderTo(source, EditRecipe(listOf(SharpenOperation(1f, 3f))), tileHeight = 2) { _, _, _ -> }
        assertEquals(9 * 7, reads)
    }

    @Test
    fun sharpenRadiusAndMaskingRoundTripAndOldRecipesKeepTheirMeaning() {
        // As the previous version wrote it (keys joined with ", ").
        val old = """{"version":1,"operations":[{"type":"sharpen", "amount":0.5}]}"""
        val parsed = EditRecipe.parse(old).recipe
        assertEquals(SharpenOperation(.5f, 1f, 0f), parsed.operations.single())
        // Unchanged settings are not written, so the old file comes back byte for byte.
        assertEquals(old, parsed.toJson())
        val tuned = EditRecipe(listOf(SharpenOperation(.5f, 2.5f, .3f)))
        assertEquals(tuned, EditRecipe.parse(tuned.toJson()).recipe)
        listOf(
            """{"type":"sharpen","amount":0.5,"radius":1000000000}""",
            """{"type":"sharpen","amount":0.5,"radius":0.5}""",
            """{"type":"sharpen","amount":0.5,"masking":2}"""
        ).forEach { operation ->
            assertThrows(operation, IllegalArgumentException::class.java) {
                EditRecipe.parse("""{"version":1,"operations":[$operation]}""")
            }
        }
    }
}
