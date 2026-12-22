/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A mask on a non-square picture whose EXIF orientation turns it: preview, export and a pre-turned file agree. */
class MaskOrientationTest {
    private val width = 40
    private val height = 30

    private fun source() = PixelBuffer(width, height, FloatArray(width * height * 4) { if (it % 4 == 3) 1f else .25f })

    // Linear mask from the top (full effect) to the bottom (none) of the picture as the user sees it, after the turn.
    private fun local() = LocalAdjustmentOperation(
        LinearGradientMask(MaskPoint(.5f, 0f), MaskPoint(.5f, 1f)), listOf(ExposureOperation(1f))
    )

    private fun red(buffer: PixelBuffer, x: Int, y: Int) = buffer.pixels[(y * buffer.width + x) * 4]

    @Test
    fun exifTurnedSourceGivesTheSameResultAsAFileThatIsAlreadyTurned() {
        val turn = RotateOperation(quarterTurns = 1)
        val exported = RecipeRenderer.render(source(), EditRecipe(listOf(turn, local())))
        val turned = RecipeRenderer.render(source(), EditRecipe(listOf(turn)))
        val direct = RecipeRenderer.render(turned, EditRecipe(listOf(local())))
        assertEquals(height, exported.width)
        assertEquals(width, exported.height)
        assertArrayEquals(direct.pixels, exported.pixels, 0f)
    }

    @Test
    fun previewAndExportBrightenTheSameEndOfATurnedPicture() {
        val recipe = EditRecipe(listOf(RotateOperation(quarterTurns = 1), local()))
        val full = RecipeRenderer.render(source(), recipe)
        val preview = RecipeRenderer.render(source(), recipe, ImageSize(15, 20))
        for (buffer in listOf(full, preview)) {
            assertTrue("portrait after a quarter turn", buffer.height > buffer.width)
            val x = buffer.width / 2
            assertTrue(red(buffer, x, 0) > red(buffer, x, buffer.height - 1))
            // Constant across the gradient: it was not turned by 90 degrees.
            assertEquals(red(buffer, 0, buffer.height / 2), red(buffer, buffer.width - 1, buffer.height / 2), 1e-6f)
        }
    }
}
