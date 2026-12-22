/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// Robolectric: the editor file's top level builds colours through android.graphics.Color.
@RunWith(RobolectricTestRunner::class)
class SidePanelRoomTest {
    // A15 in landscape: 1080 px at 2.625 = ~411 dp. Title, three chip lines and the upright wheel left the wheel 0 px.
    @Test fun landscapePhoneKeepsTheFlatWheel() {
        assertFalse(sidePanelHasRoom(411))
        assertFalse(sidePanelHasRoom(384))
    }

    @Test fun landscapeTabletGetsTheDesktopPanel() {
        assertTrue(sidePanelHasRoom(800))
        assertTrue(sidePanelHasRoom(680))
    }
}
