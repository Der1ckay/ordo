/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.junit.Assert.*
import org.junit.Test

class ImageEditorStateTest {
    @Test fun undoRedoAndDirty() {
        val state = ImageEditorState()
        assertFalse(state.isDirty)
        state.set(ExposureOperation(0.5f))
        assertTrue(state.isDirty)
        assertTrue(state.undo())
        assertFalse(state.isDirty)
        assertTrue(state.redo())
        assertEquals(0.5f, (state.recipe.operations.single() as ExposureOperation).ev)
    }

    @Test fun oneGestureMergesConsecutiveValueChanges() {
        val state = ImageEditorState()
        state.beginChange()
        state.set(ExposureOperation(0.1f))
        state.set(ExposureOperation(0.2f))
        state.set(ExposureOperation(0.3f))
        state.endChange()
        assertEquals(1, state.recipe.operations.size)
        assertEquals(0.3f, (state.recipe.operations.single() as ExposureOperation).ev)
        assertTrue(state.undo())
        assertTrue(state.recipe.operations.isEmpty())
        assertFalse(state.undo())
    }

    @Test fun resetIsUndoable() {
        val state = ImageEditorState()
        state.set(ContrastOperation(1.2f))
        state.reset()
        assertTrue(state.recipe.operations.isEmpty())
        assertTrue(state.undo())
        assertEquals(1.2f, (state.recipe.operations.single() as ContrastOperation).factor)
    }

    @Test fun settingSeveralAutomaticValuesIsOneUndoStepAndKeepsOtherTools() {
        val whiteBalance = WhiteBalanceOperation(.2f, -.1f)
        val state = ImageEditorState(EditRecipe(listOf(whiteBalance, ExposureOperation(-.5f))))
        state.setAll(listOf(
            ExposureOperation(.7f), ToneOperation(shadows = .1f), ContrastOperation(1.05f)
        ))
        assertTrue(state.recipe.operations.contains(whiteBalance))
        assertEquals(.7f, state.recipe.operations.filterIsInstance<ExposureOperation>().single().ev)
        assertTrue(state.undo())
        assertEquals(listOf(whiteBalance, ExposureOperation(-.5f)), state.recipe.operations)
        assertFalse(state.undo())
    }

    @Test fun removingLookIsUndoableAndLeavesOtherEdits() {
        val state = ImageEditorState(EditRecipe(listOf(
            ExposureOperation(0.5f), LutOperation("a".repeat(64), 0.8f)
        )))
        state.remove("lut")
        assertEquals(listOf(ExposureOperation(0.5f)), state.recipe.operations)
        assertTrue(state.undo())
        assertTrue(state.recipe.operations.last() is LutOperation)
    }

    @Test fun localAddStrokeUpdateAndDeleteAreSeparateUndoSteps() {
        val state = ImageEditorState()
        val local = LocalAdjustmentOperation(BrushMask(), listOf(ExposureOperation(.5f)))
        val index = state.addLocal(local)
        val stroke = BrushStroke(listOf(MaskPoint(.2f, .3f), MaskPoint(.4f, .5f)), .1f, .5f)
        state.updateLocal(index, local.copy(mask = BrushMask(listOf(stroke))))
        state.removeLocal(index)
        assertTrue(state.recipe.operations.isEmpty())
        assertTrue(state.undo())
        assertEquals(1, (state.recipe.operations[index] as LocalAdjustmentOperation)
            .mask.let { it as BrushMask }.strokes.size)
        assertTrue(state.undo())
        assertTrue((state.recipe.operations[index] as LocalAdjustmentOperation)
            .mask.let { it as BrushMask }.strokes.isEmpty())
        assertTrue(state.undo())
        assertTrue(state.recipe.operations.isEmpty())
    }

    @Test fun localGestureUpdatesMergeIntoOneUndoStep() {
        val state = ImageEditorState()
        val local = LocalAdjustmentOperation(
            LinearGradientMask(MaskPoint(.2f, .5f), MaskPoint(.8f, .5f)),
            listOf(ExposureOperation(.5f))
        )
        val index = state.addLocal(local)
        state.beginChange()
        state.updateLocal(index, local.copy(mask = LinearGradientMask(
            MaskPoint(.3f, .5f), MaskPoint(.8f, .5f)
        )), final = false)
        state.updateLocal(index, local.copy(mask = LinearGradientMask(
            MaskPoint(.4f, .5f), MaskPoint(.8f, .5f)
        )), final = true)
        assertTrue(state.undo())
        assertEquals(local, state.recipe.operations[index])
    }

    @Test fun eachHealStrokeIsOneUndoStep() {
        val state = ImageEditorState(EditRecipe(listOf(ExposureOperation(.2f))))
        val first = BrushStroke(listOf(MaskPoint(.4f, .4f)), .08f, .5f)
        val second = BrushStroke(listOf(MaskPoint(.6f, .6f)), .08f, .5f)
        state.updateHeal(HealOperation(listOf(first)))
        state.updateHeal(HealOperation(listOf(first, second)))
        assertEquals(2, state.recipe.operations.filterIsInstance<HealOperation>().single().strokes.size)
        assertTrue(state.undo())
        assertEquals(listOf(first), state.recipe.operations.filterIsInstance<HealOperation>().single().strokes)
        assertTrue(state.undo())
        assertTrue(state.recipe.operations.none { it is HealOperation })
        assertEquals(ExposureOperation(.2f), state.recipe.operations.single())
    }

    @Test fun lookPreviewBaseChangesForOtherEditsButNotLutStrength() {
        val exposure = ExposureOperation(0.5f)
        val lut = LutOperation("a".repeat(64), 0.8f)
        assertEquals(EditRecipe(listOf(exposure)), lookPreviewBaseRecipe(EditRecipe(listOf(exposure, lut))))
        assertEquals(
            EditRecipe(listOf(exposure)),
            lookPreviewBaseRecipe(EditRecipe(listOf(exposure, lut.copy(strength = 0.2f))))
        )
        assertNotEquals(
            lookPreviewBaseRecipe(EditRecipe(listOf(exposure, lut))),
            lookPreviewBaseRecipe(EditRecipe(listOf(ExposureOperation(1f), lut)))
        )
    }

    @Test fun cropMathForEveryChip() {
        assertEquals(NormalizedCrop(0f, 0f, 1f, 1f), cropForAspect(400, 300, CropAspect.FREE))
        assertEquals(NormalizedCrop(0f, 0f, 1f, 1f), cropForAspect(400, 300, CropAspect.ORIGINAL))
        assertCrop(cropForAspect(400, 300, CropAspect.SQUARE), 1f)
        assertCrop(cropForAspect(400, 300, CropAspect.FOUR_THREE), 4f / 3f)
        assertCrop(cropForAspect(400, 300, CropAspect.SIXTEEN_NINE), 16f / 9f)
        assertCrop(cropForAspect(400, 300, CropAspect.THREE_TWO), 3f / 2f)
    }

    @Test fun cropFrameMapsTouchesToDisplayedImageBounds() {
        assertEquals(0f, cropFractionForPosition(0f, 10f, 80f), 0f)
        assertEquals(0.5f, cropFractionForPosition(50f, 10f, 80f), 0f)
        assertEquals(1f, cropFractionForPosition(100f, 10f, 80f), 0f)
    }

    @Test fun cropCornerKeepsMinimumSizeWhenDraggedAcrossFrame() {
        val crop = NormalizedCrop(0.2f, 0.2f, 0.8f, 0.8f)
        assertEquals(
            NormalizedCrop(0.75f, 0.75f, 0.8f, 0.8f),
            moveCropCorner(crop, 0, 0.95f, 0.95f)
        )
        assertEquals(
            NormalizedCrop(0.2f, 0.2f, 0.25f, 0.25f),
            moveCropCorner(crop, 2, 0.1f, 0.1f)
        )
    }

    private fun assertCrop(crop: NormalizedCrop, ratio: Float) {
        val pixelRatio = (crop.right - crop.left) * 400f / ((crop.bottom - crop.top) * 300f)
        assertEquals(ratio, pixelRatio, 0.0001f)
        assertEquals(0.5f, (crop.left + crop.right) / 2f, 0.0001f)
        assertEquals(0.5f, (crop.top + crop.bottom) / 2f, 0.0001f)
    }

    @Test fun rulerMappingClampsAndRoundTrips() {
        assertEquals(-2f, rulerValueForPosition(-10f, 100f, -2f, 2f, 0.1f), 0f)
        assertEquals(0f, rulerValueForPosition(50f, 100f, -2f, 2f, 0.1f), 0f)
        assertEquals(2f, rulerValueForPosition(120f, 100f, -2f, 2f, 0.1f), 0f)
        assertEquals(75f, rulerPositionForValue(1f, 100f, -2f, 2f), 0.001f)
    }

    @Test fun holdToStartIsPureAndRejectsEarlyOrMovedGesture() {
        assertFalse(rulerMayStart(1_000, 1_249, false))
        assertTrue(rulerMayStart(1_000, 1_250, false))
        assertFalse(rulerMayStart(1_000, 1_500, true))
    }

    // Process death while backgrounded: the unsaved recipe returns through its JSON and still counts as unsaved.
    @Test fun unsavedEditsSurviveProcessDeathAsDirtyDraft() {
        val saved = EditRecipe(listOf(ExposureOperation(0.2f)))
        val draft = EditRecipe(listOf(ExposureOperation(0.5f), ContrastOperation(1.1f)))
        val restored = ImageEditorState(EditRecipe.parse(draft.toJson()).recipe, saved)
        assertEquals(draft, restored.recipe)
        assertTrue(restored.isDirty)
        restored.set(ExposureOperation(0.2f))
        restored.set(ContrastOperation(1f))
        assertFalse(restored.isDirty)
    }

    private fun assertCrop(expected: CropOperation, actual: EditOperation) {
        actual as CropOperation
        assertEquals(expected.left, actual.left, 1e-6f)
        assertEquals(expected.top, actual.top, 1e-6f)
        assertEquals(expected.right, actual.right, 1e-6f)
        assertEquals(expected.bottom, actual.bottom, 1e-6f)
    }

    @Test fun turnAfterCropRunsBeforeCropAndKeepsTheArea() {
        val state = ImageEditorState()
        state.set(CropOperation(.1f, .2f, .5f, .6f))
        state.set(RotateOperation(quarterTurns = 1))
        assertEquals(RotateOperation(quarterTurns = 1), state.recipe.operations[0])
        // Clockwise: (l, t, r, b) -> (1 - b, l, 1 - t, r).
        assertCrop(CropOperation(.4f, .1f, .8f, .5f), state.recipe.operations[1])
        state.set(RotateOperation(quarterTurns = 2))
        assertCrop(CropOperation(.5f, .4f, .9f, .8f), state.recipe.operations.last())
        assertEquals(2, state.recipe.operations.size)
    }

    @Test fun flipAfterCropRunsBeforeCropAndMirrorsIt() {
        val state = ImageEditorState()
        state.set(ExposureOperation(.5f))
        state.set(CropOperation(.1f, .2f, .5f, .6f))
        state.set(FlipOperation(horizontal = true))
        assertTrue(state.recipe.operations[0] is FlipOperation)
        assertCrop(CropOperation(.5f, .2f, .9f, .6f), state.recipe.operations[1])
        assertTrue(state.recipe.operations[2] is ExposureOperation)
        state.set(FlipOperation(horizontal = true, vertical = true))
        assertCrop(CropOperation(.5f, .4f, .9f, .8f), state.recipe.operations[1])
    }

    @Test fun flipBeforeATurnMirrorsTheCropVertically() {
        val state = ImageEditorState()
        state.set(FlipOperation(horizontal = false, vertical = true))
        state.set(RotateOperation(quarterTurns = 1))
        state.set(CropOperation(.1f, .2f, .5f, .6f))
        // Mirrored left to right before a quarter turn is mirrored top to bottom in the picture on screen.
        state.set(FlipOperation(horizontal = true, vertical = true))
        assertEquals(listOf("flip", "rotate", "crop"), state.recipe.operations.map { it.type })
        assertCrop(CropOperation(.1f, .4f, .5f, .8f), state.recipe.operations[2])
    }

    @Test fun straightenKeepsTheCropUnchanged() {
        val state = ImageEditorState()
        state.set(RotateOperation(quarterTurns = 1))
        state.set(CropOperation(.1f, .2f, .5f, .6f))
        state.set(RotateOperation(quarterTurns = 1, angleDegrees = 3f))
        assertEquals(CropOperation(.1f, .2f, .5f, .6f), state.recipe.operations.last())
    }

    @Test fun storedCropBeforeTurnMovesBehindItOnTheNextGeometryChange() {
        val state = ImageEditorState(EditRecipe(listOf(CropOperation(.1f, .2f, .5f, .6f), RotateOperation(1))))
        state.set(FlipOperation(vertical = true))
        assertEquals(listOf("rotate", "flip", "crop"), state.recipe.operations.map { it.type })
        // Moved behind the turn: (.4, .1, .8, .5); then mirrored top to bottom.
        assertCrop(CropOperation(.4f, .5f, .8f, .9f), state.recipe.operations[2])
    }

    // Heal spots and masks are painted on the cropped, turned picture; changing that geometry afterwards must leave
    // them on the same picture content. The source holds each pixel's own position in red and green.
    private val sourceWidth = 160
    private val sourceHeight = 100
    private val geometrySource = PixelBuffer(sourceWidth, sourceHeight, FloatArray(sourceWidth * sourceHeight * 4) {
        val pixel = it / 4
        when (it % 4) {
            0 -> (pixel % sourceWidth + .5f) / sourceWidth
            1 -> (pixel / sourceWidth + .5f) / sourceHeight
            2 -> .5f
            else -> 1f
        }
    })
    private val geometryChanges = listOf(
        CropOperation(.2f, .15f, .85f, .8f), RotateOperation(1), FlipOperation(horizontal = true),
        RotateOperation(1, 6f), CropOperation(.1f, .1f, .9f, .85f)
    )

    private fun geometryOnly(recipe: EditRecipe) = RecipeRenderer.render(geometrySource, EditRecipe(
        recipe.operations.filter { it is CropOperation || it is RotateOperation || it is FlipOperation }
    ))

    /** The source position shown at the normalised [point] of [recipe]'s picture. */
    private fun sourceAt(recipe: EditRecipe, point: MaskPoint): Pair<Float, Float> {
        val plain = geometryOnly(recipe)
        val index = ((point.y * plain.height).toInt() * plain.width + (point.x * plain.width).toInt()) * 4
        return plain.pixels[index] to plain.pixels[index + 1]
    }

    /** How strongly [recipe]'s local exposure brightens the source position ([x], [y]). */
    private fun effectAt(recipe: EditRecipe, x: Float, y: Float): Float {
        val plain = geometryOnly(recipe)
        val edited = RecipeRenderer.render(geometrySource, recipe)
        val index = (0 until plain.width * plain.height).minBy {
            Math.hypot((plain.pixels[it * 4] - x).toDouble(), (plain.pixels[it * 4 + 1] - y).toDouble())
        }
        return edited.pixels[index * 4 + 2] / plain.pixels[index * 4 + 2] - 1f
    }

    @Test fun masksStayOnTheSamePictureContentWhenGeometryChanges() {
        val masks = listOf(
            LinearGradientMask(MaskPoint(.3f, .3f), MaskPoint(.7f, .6f)),
            RadialGradientMask(MaskPoint(.5f, .5f), .3f, .15f, rotationDegrees = 30f, feather = .8f),
            BrushMask(listOf(BrushStroke(listOf(MaskPoint(.4f, .5f), MaskPoint(.6f, .5f)), .4f, 1f)))
        )
        val offsets = listOf(-.06f, 0f, .06f)
        val probes = offsets.flatMap { dx -> offsets.map { dy -> .5f + dx to .5f + dy } }
        for (mask in masks) {
            val state = ImageEditorState(
                EditRecipe(listOf(
                    CropOperation(.1f, .1f, .9f, .9f), LocalAdjustmentOperation(mask, listOf(ExposureOperation(.5f)))
                )),
                sourceSize = ImageSize(sourceWidth, sourceHeight)
            )
            val expected = probes.map { (x, y) -> effectAt(state.recipe, x, y) }
            for (change in geometryChanges) {
                state.set(change)
                probes.forEachIndexed { index, (x, y) ->
                    assertEquals("$mask after $change at $x, $y", expected[index], effectAt(state.recipe, x, y), .04f)
                }
            }
        }
    }

    @Test fun healSpotKeepsItsSourcePixelAndSizeWhenGeometryChanges() {
        val stroke = BrushStroke(listOf(MaskPoint(.4f, .6f)), .08f, .5f)
        val state = ImageEditorState(
            EditRecipe(listOf(CropOperation(.1f, .1f, .9f, .9f), HealOperation(listOf(stroke)))),
            sourceSize = ImageSize(sourceWidth, sourceHeight)
        )
        fun spot() = state.recipe.operations.filterIsInstance<HealOperation>().single().strokes.single()
        fun radiusInPixels(): Float {
            val size = RecipeRenderer.outputSize(ImageSize(sourceWidth, sourceHeight), state.recipe)
            return spot().size * minOf(size.width, size.height) / 2f
        }
        val source = sourceAt(state.recipe, spot().points.single())
        val radius = radiusInPixels()
        for (change in geometryChanges) {
            state.set(change)
            val moved = sourceAt(state.recipe, spot().points.single())
            assertEquals("x after $change", source.first, moved.first, 1.5f / sourceWidth)
            assertEquals("y after $change", source.second, moved.second, 1.5f / sourceHeight)
            assertEquals("radius after $change", radius, radiusInPixels(), 1f)
        }
    }

    @Test fun cropDraggedAcrossASpotKeepsItAndACropThatLeavesItOutDropsIt() {
        val stroke = BrushStroke(listOf(MaskPoint(.1f, .5f)), .08f, .5f)
        val state = ImageEditorState(
            EditRecipe(listOf(HealOperation(listOf(stroke)))), sourceSize = ImageSize(sourceWidth, sourceHeight)
        )
        state.beginChange()
        state.set(CropOperation(.3f, 0f, 1f, 1f))
        state.set(CropOperation(0f, 0f, 1f, 1f))
        state.endChange()
        assertEquals(stroke, state.recipe.operations.filterIsInstance<HealOperation>().single().strokes.single())
        state.set(CropOperation(.3f, 0f, 1f, 1f))
        assertTrue(state.recipe.operations.none { it is HealOperation })
        // What remains is a valid recipe that saves and loads.
        assertEquals(state.recipe, EditRecipe.parse(state.recipe.toJson()).recipe)
    }
}
