/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImageExportOptionsTest {
    @Test fun storedNamesDecodeAndUnknownValuesUseSafeDefaults() {
        assertEquals(
            ImageExportOptions(ImageExportFormat.WEBP, ImageExportSize.EDGE_2048, false),
            decodeImageExportOptions("WEBP", "EDGE_2048", false)
        )
        assertEquals(ImageExportOptions(), decodeImageExportOptions("future", "future", true))
        assertEquals(null, decodeImageExportOptions("AUTO", "ORIGINAL", true).format)
    }

    @Test fun requestedLongEdgePreservesRatioAndNeverUpscales() {
        assertEquals(ImageSize(2048, 1024), exportSizeFor(ImageSize(6000, 3000), 2048))
        assertEquals(ImageSize(540, 1080), exportSizeFor(ImageSize(2000, 4000), 1080))
        assertEquals(ImageSize(1080, 1080), exportSizeFor(ImageSize(4000, 4000), 1080))
        // 4032 x 3024 (4:3 phone photo): the short edge is rounded, the long edge is exact.
        assertEquals(ImageSize(1080, 810), exportSizeFor(ImageSize(4032, 3024), 1080))
        assertEquals(ImageSize(1080, 1), exportSizeFor(ImageSize(9000, 2), 1080))
        assertNull(exportSizeFor(ImageSize(800, 600), 1080))
        assertNull(exportSizeFor(ImageSize(1080, 600), 1080))
        assertNull(exportSizeFor(ImageSize(800, 600), null))
    }
}
