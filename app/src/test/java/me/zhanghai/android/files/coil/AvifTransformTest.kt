/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.coil

import android.graphics.Bitmap
import android.graphics.Color
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** avif-coder's AV1 path leaves 'irot'/'imir' to the caller: a rotated AVIF showed sideways below Android 12 (#411). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AvifTransformTest {
    private fun box(type: String, vararg body: ByteArray): ByteArray {
        val content = body.fold(ByteArray(0)) { all, part -> all + part }
        val size = 8 + content.size
        return byteArrayOf((size ushr 24).toByte(), (size ushr 16).toByte(), (size ushr 8).toByte(), size.toByte()) +
            type.toByteArray() + content
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    /** A still AVIF/HEIF header: item 1 is primary; [primary] and [other] are the 1-based ipco indices of each item. */
    private fun file(codec: String, properties: List<ByteArray>, primary: List<Int>, other: List<Int> = emptyList()) =
        box("ftyp", "avif".toByteArray(), bytes(0, 0, 0, 0), "mif1avif".toByteArray()) +
            box("meta", bytes(0, 0, 0, 0),
                box("hdlr", bytes(0, 0, 0, 0, 0, 0, 0, 0), "pict".toByteArray(), ByteArray(13)),
                box("pitm", bytes(0, 0, 0, 0, 0, 1)),
                box("iprp",
                    box("ipco", box(codec, bytes(0x81, 0, 0, 0)), *properties.toTypedArray()),
                    box("ipma", bytes(0, 0, 0, 0, 0, 0, 0, 2),
                        bytes(0, 1, primary.size + 1, 0x81), bytes(*primary.map { it + 1 }.toIntArray()),
                        bytes(0, 3, other.size), bytes(*other.map { it + 1 }.toIntArray()))
                )
            ) + box("mdat", ByteArray(32))

    private val ispe = box("ispe", bytes(0, 0, 0, 0, 0, 0, 0, 2, 0, 0, 0, 1))
    private fun irot(angle: Int) = box("irot", bytes(angle))
    private fun imir(axis: Int) = box("imir", bytes(axis))

    @Test
    fun readsThePrimaryImagesRotationAndMirror() {
        assertEquals(
            AvifTransform(1, 0),
            readAvifTransform(file("av1C", listOf(ispe, irot(1), imir(0)), primary = listOf(1, 2, 3)))
        )
        assertEquals(AvifTransform(3, null), readAvifTransform(file("av1C", listOf(ispe, irot(3)), listOf(1, 2))))
        assertEquals(AvifTransform(0, 1), readAvifTransform(file("av1C", listOf(ispe, imir(1)), listOf(1, 2))))
    }

    @Test
    fun nothingToDoForAnUprightPictureAnotherItemsTransformOrAnotherCodec() {
        assertNull(readAvifTransform(file("av1C", listOf(ispe), listOf(1))))
        assertNull(readAvifTransform(file("av1C", listOf(ispe, irot(1)), primary = listOf(1), other = listOf(2))))
        // HEIC and AV2 come out of avif-coder already turned.
        assertNull(readAvifTransform(file("hvcC", listOf(ispe, irot(1)), listOf(1, 2))))
        assertNull(readAvifTransform(file("av2C", listOf(ispe, irot(1)), listOf(1, 2))))
        assertNull(readAvifTransform(file("av1C", listOf(ispe, irot(1)), listOf(1, 2)).copyOf(60)))
        assertNull(readAvifTransform(ByteArray(0)))
    }

    /** A 2 × 1 picture, red left and blue right, after [transform]: its pixels row by row. */
    private fun pixels(transform: AvifTransform): Pair<Int, List<Int>> {
        val source = Bitmap.createBitmap(2, 1, Bitmap.Config.ARGB_8888)
        source.setPixel(0, 0, Color.RED)
        source.setPixel(1, 0, Color.BLUE)
        val result = source.withAvifTransform(transform)
        return result.width to (0 until result.height).flatMap { y -> (0 until result.width).map { result.getPixel(it, y) } }
    }

    @Test
    fun turnsAnticlockwiseThenMirrors() {
        assertEquals(1 to listOf(Color.BLUE, Color.RED), pixels(AvifTransform(1, null)))
        assertEquals(1 to listOf(Color.RED, Color.BLUE), pixels(AvifTransform(3, null)))
        assertEquals(2 to listOf(Color.BLUE, Color.RED), pixels(AvifTransform(0, 0)))
        assertEquals(2 to listOf(Color.BLUE, Color.RED), pixels(AvifTransform(2, null)))
        // Mirrored top to bottom after the quarter turn.
        assertEquals(1 to listOf(Color.RED, Color.BLUE), pixels(AvifTransform(1, 1)))
    }
}
