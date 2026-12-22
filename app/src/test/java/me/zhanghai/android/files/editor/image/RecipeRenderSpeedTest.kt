/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

/** The viewer renders a saved recipe once and cold; an 800 × 600 picture with every step must stay quick. */
class RecipeRenderSpeedTest {
    // A heal stroke plus every global adjustment, as saved on a phone where the viewer took 30–60 s to show it.
    private val recipe = EditRecipe.parse(
        javaClass.getResourceAsStream("/editor/viewer-slow-recipe.json")!!.bufferedReader().readText()
    ).recipe

    /** Smooth sky over a smooth surface, the boundary curving through the heal stroke; [variant] defeats the heal cache. */
    private fun photo(variant: Int, width: Int = 800, height: Int = 600) =
        PixelBuffer(width, height, FloatArray(width * height * 4).also { pixels ->
            for (y in 0 until height) for (x in 0 until width) {
                val offset = (y * width + x) * 4
                val noise = ((x * 73856093 xor y * 19349663) and 0xff) / 255f * .01f + variant * 1e-4f
                if (y < height * (.32 + .05 * sin(x * 11.0 / width))) {
                    pixels[offset] = .2f + y / (2.5f * height) + noise
                    pixels[offset + 1] = .35f + y / (2f * height) + noise
                    pixels[offset + 2] = .7f + noise
                } else {
                    pixels[offset] = .25f + x / (5f * width) + noise
                    pixels[offset + 1] = .3f + noise
                    pixels[offset + 2] = .1f + y / (10f * height) + noise
                }
                pixels[offset + 3] = 1f
            }
        })

    private var variant = 0

    /** Milliseconds for a cold render (fresh picture, so the heal cache cannot help) and the source reads it made. */
    private fun render(operations: List<EditOperation>, width: Int = 800, height: Int = 600): Pair<Long, Long> {
        val input = photo(++variant, width, height)
        var reads = 0L
        val source = object : LinearPixelSource {
            override val size = ImageSize(width, height)
            override fun read(x: Int, y: Int, destination: FloatArray) { reads++; input.copyPixel(x, y, destination) }
        }
        val started = System.nanoTime()
        RecipeRenderer.renderTo(source, EditRecipe(operations), source.size) { _, _, _ -> }
        return (System.nanoTime() - started) / 1_000_000 to reads
    }

    /** Prints the cost of every step; the numbers behind the viewer fix, not an assertion. */
    @Test
    fun timesEveryStep() {
        render(recipe.operations) // JIT warm-up
        println("SPEED empty ${render(emptyList()).first} ms")
        recipe.operations.forEach { println("SPEED ${it.type} ${render(listOf(it)).first} ms") }
        println("SPEED full (ms, source reads) ${render(recipe.operations)}")
    }

    @Test
    fun viewerRecipeAt800x600StaysCheap() {
        render(recipe.operations) // JIT warm-up
        val (millis, reads) = render(recipe.operations)
        // Deterministic: one read per output pixel plus the heal's search and fill. A step that re-reads its input
        // per pixel (a lost row cache) or a render at an inflated size multiplies this.
        assertTrue("source reads $reads", reads < 3L * 800 * 600)
        // About 1 s on a desktop JVM; the bound only catches an order-of-magnitude regression.
        assertTrue("render took $millis ms", millis < 15_000)
    }
}
