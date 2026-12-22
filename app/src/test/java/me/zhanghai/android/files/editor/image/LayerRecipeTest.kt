/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerRecipeTest {
    private val radial = RadialGradientMask(MaskPoint(.5f, .5f), .3f, .3f, feather = .5f)
    private val v1Layer = """{"type":"local_adjustment","mask":{"type":"radial_gradient","center":[0.5,0.5],""" +
        """"radius_x":0.3,"radius_y":0.3,"rotation_degrees":0,"feather":0.5,"invert":false},""" +
        """"adjustments":[{"type":"exposure","ev":1}]}"""

    private fun grey(value: Float, width: Int = 4, height: Int = 3) =
        PixelBuffer(width, height, FloatArray(width * height * 4) { if (it % 4 == 3) 1f else value })

    @Test
    fun aVersionOneLocalAdjustmentIsAFullOpacityLayerAndStaysVersionOne() {
        val recipe = EditRecipe.parse("""{"version":1,"operations":[$v1Layer]}""").recipe
        assertEquals(LocalAdjustmentOperation(radial, listOf(ExposureOperation(1f)), 1f, true), recipe.operations.single())
        assertEquals(1, recipe.fileVersion)
        assertTrue(recipe.toJson().startsWith("""{"version":1,"""))
        assertFalse(recipe.toJson().contains("opacity") || recipe.toJson().contains("visible"))
    }

    @Test
    fun layerSettingsNeedVersionTwoAndRoundTrip() {
        listOf(
            LocalAdjustmentOperation(radial, listOf(ExposureOperation(1f)), opacity = .5f),
            LocalAdjustmentOperation(radial, listOf(ExposureOperation(1f)), visible = false),
            LocalAdjustmentOperation(WholePictureMask, listOf(ContrastOperation(1.2f)))
        ).forEach { layer ->
            val recipe = EditRecipe(listOf(ExposureOperation(.2f), layer))
            assertEquals(2, recipe.fileVersion)
            val json = recipe.toJson()
            assertTrue(json, json.startsWith("""{"version":2,"""))
            assertEquals(recipe, EditRecipe.parse(json).recipe)
            assertEquals(json, EditRecipe.parse(json).recipe.toJson())
        }
    }

    @Test
    fun unknownVersionsCraftedFilesAndBadOpacityAreRefused() {
        listOf(
            """{"version":3,"operations":[]}""",
            """{"version":0,"operations":[]}""",
            // Version 1 never wrote layer settings.
            """{"version":1,"operations":[${v1Layer.dropLast(1)},"opacity":0.5}]}""",
            """{"version":1,"operations":[{"type":"local_adjustment","mask":{"type":"whole_picture"},"adjustments":[{"type":"exposure","ev":1}]}]}""",
            """{"version":2,"operations":[${v1Layer.dropLast(1)},"opacity":1.5}]}""",
            """{"version":2,"operations":[${v1Layer.dropLast(1)},"opacity":-0.1}]}"""
        ).forEach { json ->
            assertThrows(json, IllegalArgumentException::class.java) { EditRecipe.parse(json) }
        }
    }

    @Test
    fun opacityBlendsTheLayerIn() {
        val layer = LocalAdjustmentOperation(WholePictureMask, listOf(ExposureOperation(1f)), opacity = .5f)
        // Exposure +1 doubles .2 to .4; at half opacity the result is half way.
        val result = RecipeRenderer.render(grey(.2f), EditRecipe(listOf(layer)))
        result.pixels.forEachIndexed { index, value -> assertEquals("$index", if (index % 4 == 3) 1f else .3f, value, 1e-6f) }
        assertArrayEquals(layer.apply(grey(.2f)).pixels, result.pixels, 0f)
        // Zero opacity and a hidden layer change nothing.
        assertArrayEquals(grey(.2f).pixels, RecipeRenderer.render(grey(.2f), EditRecipe(listOf(layer.copy(opacity = 0f)))).pixels, 0f)
        assertArrayEquals(grey(.2f).pixels, RecipeRenderer.render(grey(.2f), EditRecipe(listOf(layer.copy(visible = false)))).pixels, 0f)
        assertArrayEquals(grey(.2f).pixels, layer.copy(visible = false).apply(grey(.2f)).pixels, 0f)
    }

    @Test
    fun opacityScalesAMaskedLayer() {
        val full = LocalAdjustmentOperation(radial, listOf(ExposureOperation(1f)))
        val input = grey(.2f, 21, 21)
        val whole = RecipeRenderer.render(input, EditRecipe(listOf(full))).pixels
        val half = RecipeRenderer.render(input, EditRecipe(listOf(full.copy(opacity = .5f)))).pixels
        for (index in whole.indices) if (index % 4 != 3) {
            assertEquals("$index", .2f + (whole[index] - .2f) * .5f, half[index], 1e-6f)
        }
    }

    @Test
    fun layerOrderMatters() {
        // Golden: exposure +1 then contrast 2 around .18 gives (.4 - .18) * 2 + .18 = .62; the other way round
        // (.2 - .18) * 2 + .18 = .22, doubled to .44.
        val exposure = LocalAdjustmentOperation(WholePictureMask, listOf(ExposureOperation(1f)))
        val contrast = LocalAdjustmentOperation(WholePictureMask, listOf(ContrastOperation(2f)))
        assertEquals(.62f, RecipeRenderer.render(grey(.2f), EditRecipe(listOf(exposure, contrast))).pixels[0], 1e-6f)
        assertEquals(.44f, RecipeRenderer.render(grey(.2f), EditRecipe(listOf(contrast, exposure))).pixels[0], 1e-6f)
        // With half opacity on the upper layer: .4 then half way to .62.
        assertEquals(.51f, RecipeRenderer.render(grey(.2f), EditRecipe(listOf(exposure, contrast.copy(opacity = .5f)))).pixels[0], 1e-6f)
    }

    @Test
    fun movingALayerIsOneUndoStep() {
        val first = LocalAdjustmentOperation(WholePictureMask, listOf(ExposureOperation(1f)))
        val second = LocalAdjustmentOperation(radial, listOf(ContrastOperation(1.2f)), opacity = .4f)
        val state = ImageEditorState(EditRecipe(listOf(ToneOperation(shadows = .2f), first, second)))
        assertEquals(2, state.moveLocal(1, 1))
        assertEquals(listOf(ToneOperation(shadows = .2f), second, first), state.recipe.operations)
        // Already on top: nothing moves, nothing is recorded.
        assertEquals(2, state.moveLocal(2, 1))
        assertEquals(1, state.moveLocal(2, -1))
        assertEquals(listOf(ToneOperation(shadows = .2f), first, second), state.recipe.operations)
        assertTrue(state.undo())
        assertEquals(listOf(ToneOperation(shadows = .2f), second, first), state.recipe.operations)
        assertTrue(state.undo())
        assertEquals(listOf(ToneOperation(shadows = .2f), first, second), state.recipe.operations)
        assertFalse(state.undo())
        // Changing opacity and hiding are one step each, too.
        state.updateLocal(2, second.copy(opacity = .8f))
        state.updateLocal(2, second.copy(opacity = .8f, visible = false))
        assertTrue(state.undo())
        assertEquals(second.copy(opacity = .8f), state.recipe.operations[2])
    }

    @Test
    fun pastingAndLooksKeepLayersApart() {
        val layer = LocalAdjustmentOperation(WholePictureMask, listOf(ExposureOperation(1f)), opacity = .3f, visible = false)
        val copied = EditRecipe(listOf(ExposureOperation(.2f), layer))
        val pasted = copied.pasteOnto(EditRecipe(listOf(CropOperation(0f, 0f, .5f, 1f))), false, ImageSize(400, 300))
        assertEquals(listOf(CropOperation(0f, 0f, .5f, 1f), ExposureOperation(.2f), layer), pasted.operations)
        // A Look carries no layers, so a saved Look stays a version-1 file.
        assertEquals(1, lookRecipe(copied).fileVersion)
        assertEquals(listOf(ExposureOperation(.2f)), lookRecipe(copied).operations)
    }
}
