/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.MessageDigest

/**
 * Version-1 recipes as saved before layers existed. The hashes were taken from the renderer and serializer of that
 * version (commit b5df96ae1); every later format must read these files and render them bit for bit the same.
 */
class RecipeV1GoldenTest {
    private val fixture = javaClass.getResourceAsStream("/editor/viewer-slow-recipe.json")!!.bufferedReader().readText()

    // Every kind of step a version-1 file can hold, local areas of all three mask types among them.
    private val allSteps = """{"version":1,"operations":[""" +
        """{"type":"crop","left":0.05,"top":0.1,"right":0.95,"bottom":0.9},""" +
        """{"type":"rotate","quarter_turns":1,"angle_degrees":3.5,"crop_to_fit":true},""" +
        """{"type":"flip","horizontal":true,"vertical":false},""" +
        """{"type":"exposure","ev":0.3},{"type":"contrast","factor":1.2},""" +
        """{"type":"white_balance","temperature":0.2,"tint":-0.1},""" +
        """{"type":"levels","black":[0.01,0.02,0.0],"white":[0.98,1.0,0.97],"gamma":[1.1,1.0,0.9]},""" +
        """{"type":"curves","master":[[0,0],[0.4,0.5],[1,1]],"red":[[0,0],[1,1]],"green":[[0,0],[0.5,0.45],[1,1]],"blue":[[0,0],[1,1]]},""" +
        """{"type":"hsl","ranges":[{"hue":10,"saturation":0.1,"lightness":0},{"hue":0,"saturation":0,"lightness":0},""" +
        """{"hue":0,"saturation":-0.2,"lightness":0.1},{"hue":0,"saturation":0,"lightness":0},{"hue":-15,"saturation":0,"lightness":0},""" +
        """{"hue":0,"saturation":0,"lightness":0},{"hue":0,"saturation":0.3,"lightness":0},{"hue":0,"saturation":0,"lightness":0}]},""" +
        """{"type":"vibrance_saturation","vibrance":0.2,"saturation":-0.1},""" +
        """{"type":"tone","highlights":-0.3,"shadows":0.4,"whites":0.1,"blacks":-0.1},""" +
        """{"type":"color_grading","shadows_hue":30,"shadows_amount":0.4,"midtones_hue":0,"midtones_amount":0,""" +
        """"highlights_hue":210,"highlights_amount":0.3,"balance":0.1,"blend":0.6},""" +
        """{"type":"noise_reduction","luminance":0.4,"color":0.5},""" +
        """{"type":"local_contrast","clarity":0.3,"texture":0.2,"dehaze":0.1},""" +
        """{"type":"sharpen","amount":0.4,"radius":1.5,"masking":0.2},""" +
        """{"type":"vignette","amount":-0.4,"midpoint":0.4,"feather":0.6},{"type":"grain","amount":0.3,"size":2},""" +
        """{"type":"local_adjustment","mask":{"type":"linear_gradient","start":[0.2,0.2],"end":[0.6,0.7]},""" +
        """"adjustments":[{"type":"exposure","ev":0.5},{"type":"white_balance","temperature":-0.2,"tint":0}]},""" +
        """{"type":"local_adjustment","mask":{"type":"radial_gradient","center":[0.5,0.5],"radius_x":0.3,"radius_y":0.2,""" +
        """"rotation_degrees":20,"feather":0.5,"invert":true},"adjustments":[{"type":"contrast","factor":0.8}]},""" +
        """{"type":"local_adjustment","mask":{"type":"brush","strokes":[{"points":[[0.3,0.3],[0.5,0.4],[0.7,0.3]],""" +
        """"size":0.1,"softness":0.5,"erase":false}]},"adjustments":[{"type":"vibrance_saturation","vibrance":0,"saturation":0.5}]}""" +
        """]}"""

    /** A smooth, slightly textured synthetic picture; deterministic, no files. */
    private fun picture(width: Int = 96, height: Int = 72) = PixelBuffer(width, height, FloatArray(width * height * 4) { index ->
        val x = index / 4 % width; val y = index / 4 / width
        when (index % 4) {
            0 -> .05f + .8f * x / width + grainNoise(x, y) * .01f
            1 -> .1f + .6f * y / height + grainNoise(x + 3, y) * .01f
            2 -> .3f + .3f * ((x + y) % 17) / 17f
            else -> 1f
        }
    })

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun renderHash(json: String) =
        sha256(RecipeRenderer.deterministicBytes(RecipeRenderer.render(picture(), EditRecipe.parse(json).recipe, tileHeight = 16)))

    private fun jsonHash(json: String) = sha256(EditRecipe.parse(json).recipe.toJson().toByteArray())

    @Test
    fun viewerRecipeRendersAndSavesAsInVersionOne() {
        println("GOLDEN viewer render ${renderHash(fixture)} json ${jsonHash(fixture)}")
        assertEquals(VIEWER_RENDER, renderHash(fixture))
        // The fixture was written by version 1 itself: it comes back byte for byte.
        assertEquals(fixture.trim(), EditRecipe.parse(fixture).recipe.toJson())
    }

    @Test
    fun everyStepKindRendersAndSavesAsInVersionOne() {
        println("GOLDEN all render ${renderHash(allSteps)} json ${jsonHash(allSteps)}")
        assertEquals(ALL_RENDER, renderHash(allSteps))
        assertEquals(ALL_JSON, jsonHash(allSteps))
    }

    private companion object {
        const val VIEWER_RENDER = "8580e3f84cfbb15cc1655ce10f0643f24cf517cc5ff1fbab611b6d59311c45af"
        const val ALL_RENDER = "91f57309f9bd308b0cda2479b23921f0930d71b2d41bfe572f7434b9abe5bef3"
        const val ALL_JSON = "b8fb016724ae69d46c51ebe59dade0743a6cca1b39c2288b6f172de32287f426"
    }
}
