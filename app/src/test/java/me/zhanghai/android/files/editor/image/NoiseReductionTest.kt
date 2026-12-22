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

class NoiseReductionTest {
    private val width = 64
    private val height = 32

    /** Grey ramp with a step in the middle: .1 → .2 on the left, .5 → .6 on the right. */
    private fun clean(x: Int) = if (x < width / 2) .1f + x * .2f / width else .5f + (x - width / 2) * .2f / width

    private fun noisy(luminanceNoise: Float, colorNoise: Float) = PixelBuffer(width, height, FloatArray(width * height * 4) { index ->
        val x = index / 4 % width; val y = index / 4 / width
        val grey = clean(x) + grainNoise(x, y) * luminanceNoise
        val tint = grainNoise(x + 1000, y) * colorNoise
        when (index % 4) {
            0 -> grey + tint
            // Green balances the tint so that the luminance stays the grey.
            1 -> grey - tint * (.2126f - .0722f) / .7152f
            2 -> grey - tint
            else -> 1f
        }
    })

    private fun luminance(buffer: PixelBuffer, x: Int, y: Int) =
        linearLuminance(buffer.pixels[(y * width + x) * 4], buffer.pixels[(y * width + x) * 4 + 1], buffer.pixels[(y * width + x) * 4 + 2])

    @Test
    fun neutralValuesLeavePixelsUnchanged() {
        val input = noisy(.01f, .01f)
        assertArrayEquals(input.pixels, NoiseReductionOperation().apply(input).pixels, 0f)
        assertArrayEquals(input.pixels, RecipeRenderer.render(input, EditRecipe(listOf(NoiseReductionOperation()))).pixels, 0f)
    }

    @Test
    fun aNoisyRampLosesVarianceWithoutLosingTheEdge() {
        val input = noisy(.01f, 0f)
        val output = NoiseReductionOperation(luminance = 1f).apply(input)
        var before = 0.0; var after = 0.0
        // Away from the step and the picture border.
        for (y in 3 until height - 3) for (x in (3..27) + (36..60)) {
            before += (luminance(input, x, y) - clean(x)).let { it * it }
            after += (luminance(output, x, y) - clean(x)).let { it * it }
        }
        assertTrue("noise variance $after of $before", after < before * .35)
        // The step keeps its height: the columns beside it are not pulled towards each other.
        val step = (5 until height - 5).map { luminance(output, 32, it) - luminance(output, 31, it) }.average()
        assertEquals(clean(32) - clean(31).toDouble(), step, .02)
    }

    @Test
    fun colorNoiseIsAveragedAndBrightnessKept() {
        val input = noisy(0f, .02f)
        val output = NoiseReductionOperation(color = 1f).apply(input)
        fun chroma(buffer: PixelBuffer) = (3 until height - 3).sumOf { y ->
            ((5..26) + (37..58)).sumOf { x ->
                (buffer.pixels[(y * width + x) * 4] - buffer.pixels[(y * width + x) * 4 + 2]).toDouble().let { it * it }
            }
        }
        assertTrue("colour noise ${chroma(output)} of ${chroma(input)}", chroma(output) < chroma(input) * .25)
        for (y in 0 until height) for (x in 0 until width) {
            assertEquals(luminance(input, x, y), luminance(output, x, y), .002f)
        }
    }

    @Test
    fun colorDoesNotBleedAcrossAColourEdge() {
        // Red beside green of equal brightness: no brightness step, only the colour difference keeps them apart.
        val input = PixelBuffer(width, 4, FloatArray(width * 4 * 4) { index ->
            val red = index / 4 % width < width / 2
            when (index % 4) { 0 -> if (red) .5f else .1f; 1 -> if (red) .1f else .2f; 2 -> .1f; else -> 1f }
        })
        val output = NoiseReductionOperation(color = 1f).apply(input)
        for (x in listOf(width / 2 - 2, width / 2 + 1)) for (channel in 0..2) {
            assertEquals(input.pixels[(width + x) * 4 + channel], output.pixels[(width + x) * 4 + channel], .002f)
        }
    }

    @Test
    fun rendererMatchesTheBufferPathTileIndependentlyAndReadsOnce() {
        val input = noisy(.01f, .02f)
        val operation = NoiseReductionOperation(.6f, .8f)
        val reference = operation.apply(input)
        val recipe = EditRecipe(listOf(operation))
        assertArrayEquals(reference.pixels, RecipeRenderer.render(input, recipe, tileHeight = 100).pixels, 0f)
        assertArrayEquals(reference.pixels, RecipeRenderer.render(input, recipe, tileHeight = 3).pixels, 0f)
        var reads = 0
        val source = object : LinearPixelSource {
            override val size = ImageSize(width, height)
            override fun read(x: Int, y: Int, destination: FloatArray) { reads++; input.copyPixel(x, y, destination) }
        }
        RecipeRenderer.renderTo(source, recipe, tileHeight = 2) { _, _, _ -> }
        assertEquals(width * height, reads)
    }

    @Test
    fun recipeRoundTripsAndRefusesValuesOutOfRange() {
        val recipe = EditRecipe(listOf(ExposureOperation(.2f), NoiseReductionOperation(.4f, .7f)))
        assertEquals(recipe, EditRecipe.parse(recipe.toJson()).recipe)
        assertEquals(recipe.toJson(), EditRecipe.parse(recipe.toJson()).recipe.toJson())
        listOf(
            """{"type":"noise_reduction","luminance":2,"color":0}""",
            """{"type":"noise_reduction","luminance":0.5,"color":-0.1}"""
        ).forEach { operation ->
            assertThrows(operation, IllegalArgumentException::class.java) {
                EditRecipe.parse("""{"version":1,"operations":[$operation]}""")
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            EditRecipe.parse("""{"version":1,"operations":[{"type":"noise_reduction","luminance":0.5,"color":0},""" +
                """{"type":"noise_reduction","luminance":0.5,"color":0}]}""")
        }
    }

    /** A 12 MP render with both strengths, the cost on a phone-sized photo; printed, bound only by an order of magnitude. */
    @Test
    fun twelveMegapixelTiming() {
        val size = ImageSize(4000, 3000)
        val source = object : LinearPixelSource {
            override val size = size
            override fun read(x: Int, y: Int, destination: FloatArray) {
                val grey = .05f + x * .5f / size.width + grainNoise(x, y) * .01f
                destination[0] = grey + grainNoise(x + 7, y) * .01f; destination[1] = grey; destination[2] = grey
                destination[3] = 1f
            }
        }
        fun time(operation: NoiseReductionOperation): Long {
            val started = System.nanoTime()
            RecipeRenderer.renderTo(source, EditRecipe(listOf(operation))) { _, _, _ -> }
            return (System.nanoTime() - started) / 1_000_000
        }
        time(NoiseReductionOperation(.5f, .5f)) // JIT warm-up
        val empty = run {
            val started = System.nanoTime()
            RecipeRenderer.renderTo(source, EditRecipe(emptyList())) { _, _, _ -> }
            (System.nanoTime() - started) / 1_000_000
        }
        val luminance = time(NoiseReductionOperation(luminance = .5f))
        val both = time(NoiseReductionOperation(.5f, .5f))
        println("SPEED 12MP empty $empty ms, noise_reduction luminance $luminance ms, luminance+color $both ms")
        assertTrue("12 MP noise reduction took $both ms", both < 60_000)
    }
}
