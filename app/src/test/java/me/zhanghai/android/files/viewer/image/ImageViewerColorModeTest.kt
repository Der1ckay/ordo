/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.image

import android.content.pm.ActivityInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class ImageViewerColorModeTest {
    @Test
    fun hdrNeedsApi34GainmapAndVisibleViewer() {
        assertEquals(
            ActivityInfo.COLOR_MODE_HDR,
            wantedImageViewerColorMode(34, hasGainmap = true, viewerVisible = true)
        )
        assertEquals(
            ActivityInfo.COLOR_MODE_DEFAULT,
            wantedImageViewerColorMode(33, hasGainmap = true, viewerVisible = true)
        )
        assertEquals(
            ActivityInfo.COLOR_MODE_DEFAULT,
            wantedImageViewerColorMode(34, hasGainmap = false, viewerVisible = true)
        )
        assertEquals(
            ActivityInfo.COLOR_MODE_DEFAULT,
            wantedImageViewerColorMode(34, hasGainmap = true, viewerVisible = false)
        )
    }
}
