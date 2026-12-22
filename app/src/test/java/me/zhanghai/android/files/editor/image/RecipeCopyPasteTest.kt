/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeCopyPasteTest {
    @Test
    fun pasteWithoutCropAndRotationKeepsOtherOperationsInOrder() {
        val recipe = EditRecipe(
            listOf(
                ExposureOperation(0.5f),
                CropOperation(0.1f, 0.1f, 0.9f, 0.9f),
                ContrastOperation(1.2f),
                RotateOperation(quarterTurns = 1),
                FlipOperation(horizontal = true),
                HealOperation(listOf(BrushStroke(listOf(MaskPoint(.5f, .5f)), .1f, .5f))),
                WhiteBalanceOperation(0.2f, -0.1f)
            )
        )

        assertEquals(
            listOf(ExposureOperation(0.5f), ContrastOperation(1.2f), WhiteBalanceOperation(0.2f, -0.1f)),
            recipe.forPaste(includeCropAndRotation = false).operations
        )
        assertEquals(
            recipe.operations.filterNot { it is HealOperation },
            recipe.forPaste(includeCropAndRotation = true).operations
        )
    }

    @Test(timeout = 10_000)
    fun pasteKeepsTheTargetsOwnGeometryHealAndOtherSteps() {
        val heal = HealOperation(listOf(BrushStroke(listOf(MaskPoint(.5f, .5f)), .1f, .5f)))
        val target = EditRecipe(listOf(
            RotateOperation(quarterTurns = 1), CropOperation(.1f, .1f, .9f, .9f), heal,
            ExposureOperation(.5f), ContrastOperation(1.2f)
        ))
        val copied = EditRecipe(listOf(CropOperation(0f, 0f, .5f, .5f), ExposureOperation(1f), VignetteOperation(-.3f)))

        val pasted = copied.pasteOnto(target, includeCropAndRotation = false, ImageSize(400, 300))

        assertEquals(listOf(
            RotateOperation(quarterTurns = 1), CropOperation(.1f, .1f, .9f, .9f), heal,
            ExposureOperation(1f), ContrastOperation(1.2f), VignetteOperation(-.3f)
        ), pasted.operations)
    }

    @Test(timeout = 10_000)
    fun pasteWithCropAndRotationReplacesTheGeometryAndKeepsHealOnItsContent() {
        val heal = HealOperation(listOf(BrushStroke(listOf(MaskPoint(.25f, .25f)), .1f, .5f)))
        val target = EditRecipe(listOf(heal, ExposureOperation(.5f)))
        val copied = EditRecipe(listOf(CropOperation(0f, 0f, .5f, .5f), ContrastOperation(1.2f)))

        val pasted = copied.pasteOnto(target, includeCropAndRotation = true, ImageSize(400, 400))

        assertEquals(CropOperation(0f, 0f, .5f, .5f), pasted.operations[0])
        // The spot at a quarter of the whole picture is the middle of the top-left quarter.
        assertEquals(MaskPoint(.5f, .5f), (pasted.operations[1] as HealOperation).strokes.single().points.single())
        assertEquals(listOf(ExposureOperation(.5f), ContrastOperation(1.2f)), pasted.operations.drop(2))
    }

    @Test(timeout = 10_000)
    fun pastedAreasStayOnTheSameContentWhenTheCropIsLeftOut() {
        val area = LocalAdjustmentOperation(
            LinearGradientMask(MaskPoint(0f, .5f), MaskPoint(1f, .5f)), listOf(ExposureOperation(1f))
        )
        // The area spans the copied picture's crop, its left half.
        val copied = EditRecipe(listOf(CropOperation(0f, 0f, .5f, 1f), area))
        val ownArea = LocalAdjustmentOperation(
            LinearGradientMask(MaskPoint(.5f, 0f), MaskPoint(.5f, 1f)), listOf(ContrastOperation(1.2f))
        )

        val pasted = copied.pasteOnto(EditRecipe(listOf(ownArea)), includeCropAndRotation = false, ImageSize(400, 400))

        val mask = (pasted.operations.single() as LocalAdjustmentOperation).mask as LinearGradientMask
        assertEquals(MaskPoint(0f, .5f), mask.start)
        assertEquals(MaskPoint(.5f, .5f), mask.end)
        // Without pasted areas the target's own stay.
        assertEquals(listOf(ExposureOperation(1f), ownArea), EditRecipe(listOf(ExposureOperation(1f)))
            .pasteOnto(EditRecipe(listOf(ownArea)), false, ImageSize(400, 400)).operations)
    }

    @Test
    fun clipboardPersistsRecipeForANewStoreInstance() {
        val preferences = FakePreferences()
        val recipe = EditRecipe(listOf(ExposureOperation(1f), ContrastOperation(0.8f)))

        assertTrue(RecipeClipboardStore(preferences).copy(recipe))

        assertEquals(recipe, RecipeClipboardStore(preferences).load())
    }

    @Test
    fun batchCountsSuccessSkipAndFailureWithoutAborting() {
        val store = RecipeBatchStore<String> { target ->
            when (target) {
                "picture" -> true
                "unsupported" -> false
                "broken" -> error("cannot read")
                else -> error("unexpected")
            }
        }

        val result = applyRecipeBatch(listOf("picture", "unsupported", "broken"), store)

        assertEquals(1, result.done)
        assertEquals(1, result.skipped)
        assertEquals(1, result.failed.size)
        assertEquals("broken", result.failed.single().target)
        assertEquals("cannot read", result.failed.single().message)
    }

    @Test
    fun aPictureTooLargeForMemoryFailsAloneAndTheBatchGoesOn() {
        val store = RecipeBatchStore<String> { target ->
            if (target == "huge") throw OutOfMemoryError("too large") else true
        }

        val result = applyRecipeBatch(listOf("huge", "picture"), store)

        assertEquals(1, result.done)
        assertEquals("huge", result.failed.single().target)
    }

    private class FakePreferences : RecipeClipboardPreferences {
        private var value: String? = null

        override fun read(): String? = value
        override fun write(value: String): Boolean {
            this.value = value
            return true
        }
    }
}
