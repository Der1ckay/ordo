/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.coil

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FallbackImageFormatTest {
    @Test
    fun detectsHeifBrands() {
        for (brand in listOf("heic", "heix", "mif1")) {
            assertEquals(brand, FallbackImageFormat.HEIF, probeFallbackImageFormat(ftyp(brand)))
        }
    }

    @Test
    fun detectsAvifBrands() {
        for (brand in listOf("avif", "avis")) {
            assertEquals(brand, FallbackImageFormat.AVIF, probeFallbackImageFormat(ftyp(brand)))
        }
    }

    @Test
    fun detectsCompatibleBrand() {
        assertEquals(FallbackImageFormat.AVIF, probeFallbackImageFormat(ftyp("mif1", "avif")))
        assertEquals(FallbackImageFormat.HEIF, probeFallbackImageFormat(ftyp("xxxx", "heic")))
    }

    @Test
    fun detectsJxlCodestreamAndContainer() {
        assertEquals(
            FallbackImageFormat.JPEG_XL,
            probeFallbackImageFormat(byteArrayOf(0xFF.toByte(), 0x0A, 0x01))
        )
        assertEquals(
            FallbackImageFormat.JPEG_XL,
            probeFallbackImageFormat(
                byteArrayOf(0, 0, 0, 12, 0x4A, 0x58, 0x4C, 0x20, 0x0D, 0x0A, 0x87.toByte(), 0x0A)
            )
        )
    }

    @Test
    fun rejectsJpegPngAndTruncatedBmff() {
        assertNull(probeFallbackImageFormat(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())))
        assertNull(probeFallbackImageFormat(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)))
        assertNull(probeFallbackImageFormat(byteArrayOf(0, 0, 0, 8, 0x66, 0x74, 0x79, 0x70)))
    }

    private fun ftyp(majorBrand: String, vararg compatibleBrands: String): ByteArray {
        val size = 16 + compatibleBrands.size * 4
        return ByteArray(size).also { bytes ->
            bytes[3] = size.toByte()
            "ftyp".writeTo(bytes, 4)
            majorBrand.writeTo(bytes, 8)
            compatibleBrands.forEachIndexed { index, brand -> brand.writeTo(bytes, 16 + index * 4) }
        }
    }

    private fun String.writeTo(bytes: ByteArray, offset: Int) {
        forEachIndexed { index, char -> bytes[offset + index] = char.code.toByte() }
    }
}
