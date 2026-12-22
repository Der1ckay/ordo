/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EditRecipeTest {
    @Test
    fun saveLoadSaveIsByteIdenticalAndUnknownOperationIsReportedAndPreserved() {
        val json = """{"version":1,"operations":[{"type":"exposure","ev":1},{"z":2,"type":"future_mask","nested":{"b":2,"a":1}}]}"""
        val loaded = EditRecipe.parse(json)
        assertEquals(listOf("future_mask"), loaded.unknownOperationTypes)
        val firstSave = loaded.recipe.toJson()
        val secondSave = EditRecipe.parse(firstSave).recipe.toJson()
        assertEquals(firstSave, secondSave)
        val unknown = JSONObject(secondSave).getJSONArray("operations").getJSONObject(1)
        assertEquals(1, unknown.getJSONObject("nested").getInt("a"))
        assertEquals(2, unknown.getJSONObject("nested").getInt("b"))
        assertEquals(2, unknown.getInt("z"))
    }

    @Test
    fun everyKnownOperationRoundTrips() {
        val recipe = EditRecipe(listOf(
            CropOperation(0.1f, 0.2f, 0.9f, 0.8f), RotateOperation(1, 2.5f, false),
            FlipOperation(true, false),
            HealOperation(listOf(BrushStroke(
                listOf(MaskPoint(.45f, .5f), MaskPoint(.55f, .5f)), .1f, .5f
            ))),
            ExposureOperation(-0.5f), ContrastOperation(1.2f),
            WhiteBalanceOperation(0.1f, -0.2f),
            LevelsOperation(listOf(0f, 0.1f, 0.2f), listOf(1f, 0.9f, 0.8f), listOf(1f, 1.1f, 0.9f)),
            CurvesOperation(master = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.6f), CurvePoint(1f, 1f))),
            HslOperation(List(8) { HslAdjustment(it.toFloat(), it / 100f, -it / 200f) }),
            VibranceSaturationOperation(0.2f, -0.1f), LutOperation("a".repeat(64), .75f),
            LocalAdjustmentOperation(
                LinearGradientMask(MaskPoint(.1f, .2f), MaskPoint(.8f, .9f), invert = true),
                listOf(ExposureOperation(.5f), ContrastOperation(1.1f))
            ),
            LocalAdjustmentOperation(
                RadialGradientMask(MaskPoint(.5f, .4f), .3f, .2f, 12f, .6f, true),
                listOf(WhiteBalanceOperation(.1f, -.1f))
            ),
            LocalAdjustmentOperation(
                BrushMask(listOf(BrushStroke(
                    listOf(MaskPoint(.1f, .1f), MaskPoint(.2f, .3f)), .15f, .4f, true
                ))),
                listOf(VibranceSaturationOperation(.2f, .1f))
            )
        ))
        val saved = recipe.toJson()
        val loaded = EditRecipe.parse(saved)
        assertTrue(loaded.unknownOperationTypes.isEmpty())
        assertEquals(saved, loaded.recipe.toJson())
    }

    @Test
    fun defaultLinearGradientKeepsTheOldJsonShape() {
        val saved = EditRecipe(listOf(LocalAdjustmentOperation(
            LinearGradientMask(MaskPoint(0f, .5f), MaskPoint(1f, .5f)),
            listOf(ExposureOperation(.1f))
        ))).toJson()
        val mask = JSONObject(saved).getJSONArray("operations").getJSONObject(0)
            .getJSONObject("mask")
        assertTrue(!mask.has("invert"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun futureRecipeVersionIsRejected() {
        EditRecipe.parse("""{"version":3,"operations":[]}""")
    }

    @Test
    fun craftedRecipesBeyondTheLimitsAreRefused() {
        fun recipe(operations: List<String>) = """{"version":1,"operations":[${operations.joinToString(",")}]}"""
        val exposure = """{"type":"exposure","ev":0.1}"""
        EditRecipe.parse(recipe(List(64) { exposure }))
        assertThrows(IllegalArgumentException::class.java) { EditRecipe.parse(recipe(List(65) { exposure })) }
        val rotate = """{"type":"rotate","quarter_turns":0,"angle_degrees":45,"crop_to_fit":false}"""
        EditRecipe.parse(recipe(List(2) { rotate }))
        assertThrows(IllegalArgumentException::class.java) { EditRecipe.parse(recipe(List(3) { rotate })) }
        val huge = """{"type":"rotate","quarter_turns":0,"angle_degrees":1e30,"crop_to_fit":true}"""
        assertThrows(IllegalArgumentException::class.java) { EditRecipe.parse(recipe(listOf(huge))) }
        val points = (0..32).joinToString(",") { "[${it / 32.0},${it / 32.0}]" }
        val identity = "[[0,0],[1,1]]"
        val curves = """{"type":"curves","master":[$points],"red":$identity,"green":$identity,"blue":$identity}"""
        assertThrows(IllegalArgumentException::class.java) { EditRecipe.parse(recipe(listOf(curves))) }
        val lut = """{"type":"lut","lut_id":"${"a".repeat(64)}","strength":1}"""
        assertThrows(IllegalArgumentException::class.java) { EditRecipe.parse(recipe(listOf(lut, lut))) }
        val linear = """{"type":"local_adjustment","adjustments":[{"type":"exposure","ev":1}],"mask":{"type":"linear_gradient","start":[0,0],"end":[1,1]}}"""
        EditRecipe.parse(recipe(List(8) { linear }))
        assertThrows(IllegalArgumentException::class.java) { EditRecipe.parse(recipe(List(9) { linear })) }
        val crop = """{"type":"crop","left":0,"top":0,"right":1,"bottom":1}"""
        assertThrows(IllegalArgumentException::class.java) {
            EditRecipe.parse(recipe(listOf(linear, crop)))
        }
        val tooManyPoints = (0..2000).joinToString(",") { "[0.5,0.5]" }
        val brush = """{"type":"local_adjustment","adjustments":[{"type":"exposure","ev":1}],"mask":{"type":"brush","strokes":[{"erase":false,"points":[$tooManyPoints],"size":0.1,"softness":0.5}]}}"""
        assertThrows(IllegalArgumentException::class.java) { EditRecipe.parse(recipe(listOf(brush))) }
        val stroke = """{"erase":false,"points":[[0.5,0.5]],"size":0.1,"softness":0.5}"""
        val tooManyStrokes = """{"type":"local_adjustment","adjustments":[{"type":"exposure","ev":1}],"mask":{"type":"brush","strokes":[${List(201) { stroke }.joinToString(",")}]}}"""
        assertThrows(IllegalArgumentException::class.java) {
            EditRecipe.parse(recipe(listOf(tooManyStrokes)))
        }
        val infinite = linear.replace("\"ev\":1", "\"ev\":1e999")
        assertThrows(Exception::class.java) { EditRecipe.parse(recipe(listOf(infinite))) }
    }

    @Test
    fun totalBrushPointsAcrossMasksAreBounded() {
        fun points(count: Int) = List(count) { MaskPoint(.5f, .5f) }
        fun local(pointCounts: List<Int>) = LocalAdjustmentOperation(
            BrushMask(pointCounts.map { BrushStroke(points(it), .1f, .5f) }),
            listOf(ExposureOperation(.1f))
        )
        val atLimit = listOf(local(List(5) { MAX_BRUSH_POINTS }), local(List(5) { MAX_BRUSH_POINTS }))
        requireSafeLimits(atLimit)
        val overLimit = listOf(
            atLimit[0],
            local(List(5) { MAX_BRUSH_POINTS } + listOf(1))
        )
        assertThrows(IllegalArgumentException::class.java) { requireSafeLimits(overLimit) }
    }

    @Test
    fun healLimitsAndOrderingAreEnforced() {
        fun stroke(size: Float = .1f, points: Int = 1) = BrushStroke(
            List(points) { MaskPoint(.5f, .5f) }, size, .5f
        )
        requireSafeLimits(listOf(HealOperation(List(MAX_HEAL_STROKES) { stroke() })))
        assertThrows(IllegalArgumentException::class.java) {
            requireSafeLimits(listOf(HealOperation(List(MAX_HEAL_STROKES + 1) { stroke() })))
        }
        assertThrows(IllegalArgumentException::class.java) {
            requireSafeLimits(listOf(HealOperation(listOf(stroke(MAX_HEAL_SIZE + .01f)))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            requireSafeLimits(listOf(HealOperation(listOf(stroke())), HealOperation(listOf(stroke()))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            requireSafeLimits(listOf(ExposureOperation(.1f), HealOperation(listOf(stroke()))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            requireSafeLimits(listOf(HealOperation(listOf(stroke())), CropOperation(0f, 0f, 1f, 1f)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            requireSafeLimits(listOf(
                HealOperation(List(10) { stroke(points = MAX_BRUSH_POINTS) }),
                LocalAdjustmentOperation(
                    BrushMask(listOf(stroke(points = 1))), listOf(ExposureOperation(.1f))
                )
            ))
        }
    }

    @Test
    fun nestedAdjustmentsCountAgainstOperationLimitAndTypesMayNotRepeat() {
        val mask = LinearGradientMask(MaskPoint(0f, 0f), MaskPoint(1f, 1f))
        val fourValues = listOf(
            ExposureOperation(.1f), ContrastOperation(1.1f), WhiteBalanceOperation(.1f, 0f),
            VibranceSaturationOperation(.1f, 0f)
        )
        requireSafeLimits(List(24) { ExposureOperation(.1f) } +
            List(8) { LocalAdjustmentOperation(mask, fourValues) })
        assertThrows(IllegalArgumentException::class.java) {
            requireSafeLimits(List(25) { ExposureOperation(.1f) } +
                List(8) { LocalAdjustmentOperation(mask, fourValues) })
        }
        assertThrows(IllegalArgumentException::class.java) {
            requireSafeLimits(listOf(LocalAdjustmentOperation(
                mask, listOf(ExposureOperation(.1f), ExposureOperation(.2f))
            )))
        }
        assertThrows(IllegalArgumentException::class.java) {
            requireSafeLimits(listOf(LocalAdjustmentOperation(
                mask, fourValues + ExposureOperation(.2f)
            )))
        }
    }

    @Test
    fun unknownLutRendersAsIdentityAndIsReported() {
        val input = PixelBuffer(1, 1, floatArrayOf(.1f, .2f, .3f, 1f))
        val id = "b".repeat(64)
        val missing = mutableListOf<String>()
        val rendered = RecipeRenderer.render(input, EditRecipe(listOf(LutOperation(id, 1f))),
            lutResolver = LutResolver { null }, onMissingLut = missing::add)
        assertArrayEquals(input.pixels, rendered.pixels, 0f)
        assertEquals(listOf(id), missing)
    }

    @Test
    fun aRotationThatWouldGrowPastTheRenderLimitIsRefused() {
        val recipe = EditRecipe(listOf(RotateOperation(angleDegrees = 45f, cropToFit = false)))
        RecipeRenderer.outputSize(ImageSize(8192, 6144), recipe)
        assertThrows(IllegalArgumentException::class.java) { RecipeRenderer.outputSize(ImageSize(20000, 20000), recipe) }
    }
}
