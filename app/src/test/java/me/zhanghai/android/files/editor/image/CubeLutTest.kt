/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import java.io.ByteArrayInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CubeLutTest {
    @Test
    fun validFileWithTitleCommentsAndBlankLinesParses() {
        val lut = CubeLutParser.parse("""
            # generated test LUT
            TITLE "Identity"

            LUT_3D_SIZE 2 # inline comment
            0 0 0
            1 0 0
            0 1 0
            1 1 0
            0 0 1
            1 0 1
            0 1 1
            1 1 1
        """.trimIndent().toByteArray())
        assertEquals("Identity", lut.title)
        assertEquals(2, lut.size)
        assertEquals(24, lut.values.size)
    }

    @Test
    fun domainScalesInputBeforeInterpolation() {
        val lut = CubeLutParser.parse("""
            LUT_3D_SIZE 2
            DOMAIN_MIN -1 -1 -1
            DOMAIN_MAX 1 1 1
            0 0 0
            1 0 0
            0 1 0
            1 1 0
            0 0 1
            1 0 1
            0 1 1
            1 1 1
        """.trimIndent().toByteArray())
        val result = FloatArray(3)
        lut.sample(0f, 0f, 0f, result)
        assertArrayEquals(floatArrayOf(.5f, .5f, .5f), result, 0f)
    }

    @Test
    fun resolveInputRangeActsAsTheDomain() {
        val lut = CubeLutParser.parse("""
            LUT_3D_SIZE 2
            LUT_3D_INPUT_RANGE -1.0 1.0
            0 0 0
            1 0 0
            0 1 0
            1 1 0
            0 0 1
            1 0 1
            0 1 1
            1 1 1
        """.trimIndent().toByteArray())
        val result = FloatArray(3)
        lut.sample(0f, 0f, 0f, result)
        assertArrayEquals(floatArrayOf(.5f, .5f, .5f), result, 0f)
    }

    @Test
    fun unsupportedAndMalformedFilesAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            CubeLutParser.parse("LUT_1D_SIZE 2\n0 0 0\n1 1 1".toByteArray())
        }
        listOf(1, 66).forEach { size ->
            assertThrows(IllegalArgumentException::class.java) {
                CubeLutParser.parse("LUT_3D_SIZE $size".toByteArray())
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            CubeLutParser.parse("LUT_3D_SIZE 2\n0 0 0".toByteArray())
        }
        assertThrows(IllegalArgumentException::class.java) {
            CubeLutParser.parse(identityCube().replaceFirst("0 0 0", "NaN 0 0").toByteArray())
        }
        assertThrows(IllegalArgumentException::class.java) {
            CubeLutParser.parse(("DOMAIN_MIN 1 0 0\nDOMAIN_MAX 1 1 1\n" + identityCube()).toByteArray())
        }
    }

    @Test
    fun valuesBeyondTheDeclaredSizeStopTheParseAtTheFirstSurplusLine() {
        // A size-2 cube has eight lines of data; a crafted file must not be collected to the end first (#411).
        val text = "LUT_3D_SIZE 2\n" + "0.5 0.5 0.5\n".repeat(100_000)
        val error = assertThrows(IllegalArgumentException::class.java) { CubeLutParser.parse(text.toByteArray()) }
        assertTrue(error.message, error.message!!.endsWith("line 10"))
    }

    @Test(timeout = 60_000)
    fun aFullSize65CubeWithSixDecimalsIsAccepted() {
        val text = StringBuilder("LUT_3D_SIZE 65\n")
        for (b in 0 until 65) for (g in 0 until 65) for (r in 0 until 65) {
            text.append(String.format(java.util.Locale.ROOT, "%.6f %.6f %.6f\n", r / 64f, g / 64f, b / 64f))
        }
        val bytes = text.toString().toByteArray()
        assertTrue(bytes.size > 4 * 1024 * 1024)

        val lut = CubeLutParser.parse(ByteArrayInputStream(bytes))

        val result = FloatArray(3)
        lut.sample(.25f, .5f, .75f, result)
        assertArrayEquals(floatArrayOf(.25f, .5f, .75f), result, 0.00001f)
    }

    @Test
    fun fileLargerThanTheLimitIsRejectedWhileReading() {
        val bytes = ByteArray(MAX_CUBE_FILE_BYTES + 1) { ' '.code.toByte() }
        assertThrows(IllegalArgumentException::class.java) {
            CubeLutParser.parse(ByteArrayInputStream(bytes))
        }
    }

    @Test
    fun identityInterpolationReturnsInputAndKnownCornersAreExact() {
        val lut = CubeLutParser.parse(identityCube().toByteArray())
        val result = FloatArray(3)
        lut.sample(.23f, .61f, .87f, result)
        assertArrayEquals(floatArrayOf(.23f, .61f, .87f), result, 0.000001f)
        lut.sample(1f, 0f, 1f, result)
        assertArrayEquals(floatArrayOf(1f, 0f, 1f), result, 0f)
    }

    @Test
    fun strengthZeroIsUnchangedAndStrengthOneAppliesLut() {
        val inverse = CubeLutParser.parse(inverseCube().toByteArray())
        val resolver = LutResolver { inverse }
        val input = PixelBuffer(1, 1, floatArrayOf(.25f, .5f, .75f, .4f))
        val id = "a".repeat(64)
        val zero = RecipeRenderer.render(input, EditRecipe(listOf(LutOperation(id, 0f))), lutResolver = resolver)
        assertArrayEquals(input.pixels, zero.pixels, 0f)
        val one = RecipeRenderer.render(input, EditRecipe(listOf(LutOperation(id, 1f))), lutResolver = resolver)
        assertEquals(srgbToLinear(1f - linearToSrgb(.25f)), one.pixels[0], 0.000001f)
        assertEquals(srgbToLinear(1f - linearToSrgb(.5f)), one.pixels[1], 0.000001f)
        assertEquals(srgbToLinear(1f - linearToSrgb(.75f)), one.pixels[2], 0.000001f)
        assertEquals(.4f, one.pixels[3], 0f)
    }

    private fun identityCube() = """
        LUT_3D_SIZE 2
        0 0 0
        1 0 0
        0 1 0
        1 1 0
        0 0 1
        1 0 1
        0 1 1
        1 1 1
    """.trimIndent()

    private fun inverseCube() = """
        LUT_3D_SIZE 2
        1 1 1
        0 1 1
        1 0 1
        0 0 1
        1 1 0
        0 1 0
        1 0 0
        0 0 0
    """.trimIndent()
}
