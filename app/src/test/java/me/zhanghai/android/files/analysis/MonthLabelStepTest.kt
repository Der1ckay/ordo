/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.analysis

import org.junit.Assert.assertEquals
import org.junit.Test

class MonthLabelStepTest {
    @Test
    fun everyMonthWhenTheLabelsFit() {
        assertEquals(1, monthLabelStep(labelWidth = 60f, slotWidth = 80f))
    }

    @Test
    fun everySecondOrThirdMonthOnANarrowPhone() {
        assertEquals(2, monthLabelStep(labelWidth = 60f, slotWidth = 40f))
        assertEquals(3, monthLabelStep(labelWidth = 60f, slotWidth = 25f))
    }

    @Test
    fun aChartWithoutWidthYetKeepsEveryLabel() {
        assertEquals(1, monthLabelStep(labelWidth = 60f, slotWidth = 0f))
    }
}
