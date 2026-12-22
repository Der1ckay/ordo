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

class ColorGradingTest {
    /** Grey pixels whose square-rooted luminance is each of [tones]. */
    private fun ramp(vararg tones: Float) =
        PixelBuffer(tones.size, 1, FloatArray(tones.size * 4) { if (it % 4 == 3) 1f else tones[it / 4] * tones[it / 4] })

    private fun pixel(buffer: PixelBuffer, index: Int) = buffer.pixels.copyOfRange(index * 4, index * 4 + 3)

    @Test
    fun neutralValuesLeavePixelsUnchanged() {
        val input = PixelBuffer(4, 2, FloatArray(32) { index -> if (index % 4 == 3) 1f else ((index * 13) % 7) / 6f })
        // Hues and band settings without any strength change nothing.
        listOf(ColorGradingOperation(), ColorGradingOperation(shadowsHue = 40f, highlightsHue = 200f, balance = .5f, blend = 1f))
            .forEach { operation ->
                assertArrayEquals(input.pixels, operation.apply(input).pixels, 0f)
                assertArrayEquals(input.pixels, RecipeRenderer.render(input, EditRecipe(listOf(operation))).pixels, 0f)
                assertTrue(operation.isNeutral())
            }
    }

    @Test
    fun aTintedGreyRampSplitsIntoItsBands() {
        // Red shadows, blue highlights, untouched midtones; values from the formula worked out by hand (golden).
        val result = ColorGradingOperation(shadowsHue = 0f, shadowsAmount = 1f, highlightsHue = 240f, highlightsAmount = 1f)
            .apply(ramp(.1f, .3f, .5f, .7f, .9f))
        val expected = listOf(
            floatArrayOf(.039708f, .001979f, .001979f),
            floatArrayOf(.140825f, .076277f, .076277f),
            floatArrayOf(.25f, .25f, .25f),
            floatArrayOf(.479289f, .479289f, .627642f),
            floatArrayOf(.781631f, .781631f, 1.174555f)
        )
        expected.forEachIndexed { index, rgb -> assertArrayEquals("pixel $index", rgb, pixel(result, index), .0001f) }
        // Every pixel keeps its luminance; only the colour moves.
        floatArrayOf(.1f, .3f, .5f, .7f, .9f).forEachIndexed { index, tone ->
            val rgb = pixel(result, index)
            assertEquals(tone * tone, linearLuminance(rgb[0], rgb[1], rgb[2]), tone * tone * 1e-5f)
        }
    }

    @Test
    fun balanceMovesTheSplitBetweenShadowsAndHighlights() {
        fun tilt(balance: Float): Float {
            val rgb = pixel(ColorGradingOperation(0f, 1f, 0f, 0f, 240f, 1f, balance).apply(ramp(.45f)), 0)
            return rgb[2] - rgb[0] // positive: blue highlight tint, negative: red shadow tint
        }
        assertTrue(tilt(1f) > .02f)
        assertTrue(tilt(-1f) < -.02f)
        assertEquals(0f, tilt(0f), 1e-6f)
    }

    @Test
    fun midtonesAndBlend() {
        val mid = pixel(ColorGradingOperation(midtonesHue = 120f, midtonesAmount = 1f).apply(ramp(.5f)), 0)
        assertTrue("green midtone ${mid.toList()}", mid[1] > mid[0] && mid[1] > mid[2])
        // A wider blend lets the shadow tint reach further up.
        fun redAt(blend: Float) = pixel(ColorGradingOperation(shadowsAmount = 1f, blend = blend).apply(ramp(.38f)), 0)
            .let { it[0] - it[2] }
        assertEquals(0f, redAt(0f), 1e-6f)
        assertTrue(redAt(1f) > .01f)
    }

    @Test
    fun rendererMatchesTheBufferPath() {
        val input = PixelBuffer(11, 7, FloatArray(11 * 7 * 4) { index -> if (index % 4 == 3) 1f else ((index * 31) % 89) / 88f * 1.1f })
        val operation = ColorGradingOperation(30f, .6f, 180f, .3f, 260f, .8f, -.3f, .7f)
        assertArrayEquals(operation.apply(input).pixels, RecipeRenderer.render(input, EditRecipe(listOf(operation))).pixels, 0f)
    }

    @Test
    fun recipeRoundTripsAndRefusesValuesOutOfRange() {
        val recipe = EditRecipe(listOf(ColorGradingOperation(30f, .6f, 180f, .3f, 260f, .8f, -.3f, .7f)))
        assertEquals(recipe, EditRecipe.parse(recipe.toJson()).recipe)
        assertEquals(recipe.toJson(), EditRecipe.parse(recipe.toJson()).recipe.toJson())
        val valid = mapOf(
            "shadows_hue" to "0", "shadows_amount" to "0.5", "midtones_hue" to "0", "midtones_amount" to "0",
            "highlights_hue" to "0", "highlights_amount" to "0", "balance" to "0", "blend" to "0.5"
        )
        listOf("shadows_hue" to "400", "highlights_amount" to "1.5", "balance" to "-2", "blend" to "NaN").forEach { (key, value) ->
            val fields = (valid + (key to value)).entries.joinToString(",") { "\"${it.key}\":${it.value}" }
            assertThrows(key, Exception::class.java) {
                EditRecipe.parse("""{"version":1,"operations":[{"type":"color_grading",$fields}]}""")
            }
        }
    }
}
