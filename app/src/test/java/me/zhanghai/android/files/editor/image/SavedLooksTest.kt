/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SavedLooksTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val local = LocalAdjustmentOperation(
        RadialGradientMask(MaskPoint(.5f, .5f), .2f, .2f, 0f, .5f), listOf(ExposureOperation(.5f))
    )
    private val edit = EditRecipe(listOf(
        CropOperation(.1f, .1f, .9f, .9f), RotateOperation(1), ExposureOperation(.4f), ToneOperation(shadows = .3f),
        ColorGradingOperation(shadowsHue = 30f, shadowsAmount = .5f), SharpenOperation(.5f, 2f, .3f), local
    ))

    @Test
    fun aLookKeepsOnlyThePictureIndependentSteps() {
        assertEquals(
            listOf(ExposureOperation(.4f), ToneOperation(shadows = .3f), ColorGradingOperation(shadowsHue = 30f, shadowsAmount = .5f),
                SharpenOperation(.5f, 2f, .3f)),
            lookRecipe(edit).operations
        )
    }

    @Test
    fun savedLooksSurviveARestartAndCanBeRenamedAndDeleted() {
        val directory = folder.newFolder("looks")
        val first = SavedLookStore(directory).save("  Evening  ", edit, now = 1)
        val second = SavedLookStore(directory).save("Bright", EditRecipe(listOf(ExposureOperation(1f))), now = 2)
        assertEquals("Evening", first.name)
        // A new store, as after a process restart, reads the same Looks back, newest first.
        val restarted = SavedLookStore(directory)
        assertEquals(listOf(second, first), restarted.list())
        restarted.rename(first.id, "Dusk")
        assertEquals(listOf("Bright", "Dusk"), SavedLookStore(directory).list().map { it.name })
        assertEquals(first.recipe, SavedLookStore(directory).list().last().recipe)
        restarted.delete(second.id)
        assertEquals(listOf(first.id), SavedLookStore(directory).list().map { it.id })
        assertEquals(0, directory.listFiles()!!.count { it.name.endsWith(".tmp") })
    }

    @Test
    fun badNamesAndEmptyLooksAreRefusedAndDamagedFilesSkipped() {
        val directory = folder.newFolder("looks")
        val store = SavedLookStore(directory)
        assertThrows(IllegalArgumentException::class.java) { store.save("   ", edit) }
        assertThrows(IllegalArgumentException::class.java) { store.save("x".repeat(MAX_LOOK_NAME_LENGTH + 1), edit) }
        // Only a crop: nothing a Look could carry.
        assertThrows(IllegalArgumentException::class.java) { store.save("Crop", EditRecipe(listOf(CropOperation(0f, 0f, .5f, .5f)))) }
        assertThrows(IllegalArgumentException::class.java) { store.rename("../escape", "x") }
        val kept = store.save("Kept", edit)
        File(directory, "00000000-0000-0000-0000-000000000000.json").writeText("{not json")
        File(directory, "11111111-1111-1111-1111-111111111111.json").writeText("""{"name":"Bad","recipe":{"version":99,"operations":[]}}""")
        assertEquals(listOf(kept), store.list())
    }

    @Test
    fun aLookAppliesTheSameValuesOnAnotherPicture() {
        val look = lookRecipe(edit)
        val other = EditRecipe(listOf(
            CropOperation(0f, 0f, .5f, 1f), ExposureOperation(-1f), VibranceSaturationOperation(saturation = .2f), local
        ))
        val applied = applyLook(other, look, ImageSize(400, 300))
        // The Look's values replace the picture's own, other steps and the picture's crop and areas stay.
        look.operations.forEach { step -> assertTrue("$step", step in applied.operations) }
        assertTrue(ExposureOperation(-1f) !in applied.operations)
        assertEquals(CropOperation(0f, 0f, .5f, 1f), applied.operations.first())
        assertTrue(VibranceSaturationOperation(saturation = .2f) in applied.operations)
        assertEquals(local, applied.operations.last())
        // Applied to a picture with the Look's own values, nothing changes.
        assertEquals(applied, applyLook(applied, look, ImageSize(400, 300)))
    }
}
