/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageExportFormatTest {
    @Test fun extensionsMatchEverySelectableFormat() {
        assertEquals("jpg", ImageExportFormat.JPEG.extension)
        assertEquals("png", ImageExportFormat.PNG.extension)
        assertEquals("webp", ImageExportFormat.WEBP.extension)
    }

    @Test fun onlyJpegGivesWayToTransparency() {
        assertEquals(ImageExportFormat.PNG, ImageExportFormat.JPEG.forPicture(transparent = true, png = false))
        assertEquals(ImageExportFormat.JPEG, ImageExportFormat.JPEG.forPicture(transparent = false, png = false))
        assertEquals(ImageExportFormat.WEBP, ImageExportFormat.WEBP.forPicture(transparent = true, png = true))
        assertEquals(ImageExportFormat.PNG, ImageExportFormat.PNG.forPicture(transparent = false, png = false))
    }

    // The default: an AI cut-out (-freigestellt.png) or any PNG must not lose its transparency or become lossy.
    @Test fun automaticKeepsPngAndTransparentPicturesAsPngAndMakesJpegOfTheRest() {
        val automatic: ImageExportFormat? = ImageExportOptions().format
        assertEquals(null, automatic)
        assertEquals(ImageExportFormat.PNG, automatic.forPicture(transparent = false, png = true))
        assertEquals(ImageExportFormat.PNG, automatic.forPicture(transparent = true, png = true))
        assertEquals(ImageExportFormat.PNG, automatic.forPicture(transparent = true, png = false))
        assertEquals(ImageExportFormat.JPEG, automatic.forPicture(transparent = false, png = false))
    }

    @Test fun anExplicitJpegOfAnOpaquePngStaysJpeg() {
        assertEquals(ImageExportFormat.JPEG, ImageExportFormat.JPEG.forPicture(transparent = false, png = true))
    }

    @Test fun pngHeaderIsRecognised() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0)
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
        assertEquals(true, png.isPngHeader())
        assertEquals(false, jpeg.isPngHeader())
        assertEquals(false, png.copyOf(4).isPngHeader())
        assertEquals(ImageExportFormat.PNG, imageExportFormat(png))
        assertEquals(ImageExportFormat.JPEG, imageExportFormat(jpeg))
        assertEquals(ImageExportFormat.PNG, imageExportFormat(jpeg, transparent = true))
    }
}
