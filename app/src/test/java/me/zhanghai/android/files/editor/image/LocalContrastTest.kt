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
import kotlin.math.sqrt

class LocalContrastTest {
    /** A vertical edge from grey [left] to grey [right] in the middle of a [width] × [height] picture. */
    private fun edge(width: Int, height: Int, left: Float = .1f, right: Float = .4f) =
        PixelBuffer(width, height, FloatArray(width * height * 4) { index ->
            if (index % 4 == 3) 1f else if (index / 4 % width < width / 2) left else right
        })

    private fun grey(buffer: PixelBuffer, x: Int, y: Int = buffer.height / 2) = buffer.pixels[(y * buffer.width + x) * 4 + 1]

    @Test
    fun neutralValuesLeavePixelsUnchanged() {
        val input = edge(40, 20)
        assertArrayEquals(input.pixels, LocalContrastOperation().apply(input).pixels, 0f)
        assertArrayEquals(input.pixels, RecipeRenderer.render(input, EditRecipe(listOf(LocalContrastOperation()))).pixels, 0f)
        assertTrue(LocalContrastOperation().isNeutral())
    }

    @Test
    fun clarityRaisesTheContrastAtAnEdgeAndLeavesFlatAreas() {
        val input = edge(512, 64)
        val result = LocalContrastOperation(clarity = 1f).apply(input)
        // Golden behaviour: an overshoot on both sides of the edge, fading with distance, nothing far away.
        assertTrue("dark side darker: ${grey(result, 254)}", grey(result, 254) < .1f * .9f)
        assertTrue("bright side brighter: ${grey(result, 257)}", grey(result, 257) > .4f * 1.05f)
        assertTrue(grey(result, 254) < grey(result, 230))
        assertEquals(.1f, grey(result, 10), .001f)
        assertEquals(.4f, grey(result, 500), .001f)
        // Negative clarity softens the same edge instead.
        val softened = LocalContrastOperation(clarity = -1f).apply(input)
        assertTrue(grey(softened, 254) > .1f && grey(softened, 257) < .4f)
        // Colour is kept: a grey picture stays grey.
        assertEquals(result.pixels[(32 * 512 + 254) * 4], result.pixels[(32 * 512 + 254) * 4 + 2], 1e-6f)
    }

    @Test
    fun textureReachesLessFarThanClarity() {
        val input = edge(512, 64)
        val texture = LocalContrastOperation(texture = 1f).apply(input)
        val clarity = LocalContrastOperation(clarity = 1f).apply(input)
        assertTrue(grey(texture, 255) < .1f)
        // Sixteen pixels out (3 % of the width) texture has gone back to the plain value; clarity still acts.
        assertEquals(.1f, grey(texture, 240), .0005f)
        assertTrue(abs(grey(clarity, 240) - .1f) > .002f)
    }

    @Test
    fun dehazeRestoresContrastLostToHaze() {
        // A scene with dark and mid tones under a uniform grey veil: I = J t + A (1 - t).
        val width = 128; val height = 64
        val scene = FloatArray(width * height * 4) { index ->
            val x = index / 4 % width; val y = index / 4 / width
            if (index % 4 == 3) 1f else .02f + .3f * (((x / 16) + (y / 16)) % 2) + .05f * (index % 4)
        }
        val hazy = PixelBuffer(width, height, FloatArray(scene.size) { if (it % 4 == 3) 1f else scene[it] * .5f + .7f * .5f })
        fun spread(buffer: PixelBuffer) = buffer.pixels.filterIndexed { index, _ -> index % 4 == 1 }.let { values ->
            val mean = values.average(); sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size)
        }
        val dehazed = LocalContrastOperation(dehaze = 1f).apply(hazy)
        assertTrue("contrast ${spread(dehazed)} vs ${spread(hazy)}", spread(dehazed) > spread(hazy) * 1.3)
        // The darkest channel comes down towards the scene's.
        assertTrue(dehazed.pixels.filterIndexed { index, _ -> index % 4 != 3 }.min() < hazy.pixels.min() - .1f)
        // Negative dehaze adds haze: less contrast.
        assertTrue(spread(LocalContrastOperation(dehaze = -1f).apply(hazy)) < spread(hazy) * .8)
    }

    @Test
    fun rendererMatchesTheBufferPathForEveryTileHeight() {
        val input = PixelBuffer(97, 61, FloatArray(97 * 61 * 4) { index -> if (index % 4 == 3) 1f else ((index * 29) % 83) / 82f })
        val operation = LocalContrastOperation(.7f, -.4f, .5f)
        val reference = operation.apply(input)
        val recipe = EditRecipe(listOf(operation))
        listOf(1, 7, 64, 100).forEach { tileHeight ->
            assertArrayEquals("tile $tileHeight", reference.pixels, RecipeRenderer.render(input, recipe, tileHeight = tileHeight).pixels, 0f)
        }
    }

    @Test
    fun aPreviewSizedRenderShowsWhatTheFullRenderDoes() {
        // The maps live on a grid relative to the picture, so a quarter-size render matches the full one, reduced.
        val operation = LocalContrastOperation(clarity = 1f)
        val full = operation.apply(edge(1024, 256))
        val small = operation.apply(edge(256, 64))
        for (x in listOf(20, 100, 120, 126, 127, 128, 129, 131, 136, 160, 240)) {
            val average = (0..3).map { grey(full, x * 4 + it, 128) }.average().toFloat()
            assertEquals("x $x", average, grey(small, x, 32), .015f)
        }
    }

    @Test
    fun mapsStayAFewMegabytesForAHugePicture() {
        val grid = localContrastGridSize(ImageSize(20_000, 10_000))
        assertEquals(ImageSize(512, 256), grid)
        // Three float maps kept for the render, plus the same again while they are built.
        assertTrue(6L * grid.width * grid.height * 4 <= 4L * 1024 * 1024)
        assertEquals(ImageSize(300, 200), localContrastGridSize(ImageSize(300, 200)))
    }

    @Test
    fun recipeRoundTripsAndRefusesValuesOutOfRange() {
        val recipe = EditRecipe(listOf(LocalContrastOperation(.3f, -.2f, .5f)))
        assertEquals(recipe, EditRecipe.parse(recipe.toJson()).recipe)
        assertEquals(recipe.toJson(), EditRecipe.parse(recipe.toJson()).recipe.toJson())
        assertThrows(IllegalArgumentException::class.java) {
            EditRecipe.parse("""{"version":1,"operations":[{"type":"local_contrast","clarity":2,"texture":0,"dehaze":0}]}""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            val step = """{"type":"local_contrast","clarity":0.5,"texture":0,"dehaze":0}"""
            EditRecipe.parse("""{"version":1,"operations":[$step,$step]}""")
        }
    }
}
