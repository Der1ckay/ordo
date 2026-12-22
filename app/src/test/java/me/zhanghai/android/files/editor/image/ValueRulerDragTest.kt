/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.junit.Assert.assertEquals
import org.junit.Test

class ValueRulerDragTest {
    @Test
    fun theNeutralValueHoldsForOneStepEachSide() {
        assertEquals(0f, heldValue(raw = .009f, neutral = 0f, hold = .01f), 1e-6f)
        assertEquals(0f, heldValue(raw = -.01f, neutral = 0f, hold = .01f), 1e-6f)
    }

    @Test
    fun beyondTheHoldEveryStepIsReachable() {
        // No gap after the hold: one step past it shows +1, not +2.
        assertEquals(.01f, heldValue(raw = .02f, neutral = 0f, hold = .01f), 1e-6f)
        assertEquals(-.07f, heldValue(raw = -.08f, neutral = 0f, hold = .01f), 1e-6f)
        assertEquals(1.13f, heldValue(raw = 1.14f, neutral = 1f, hold = .01f), 1e-6f)
    }

    @Test
    fun rawValueIsTheInverseOfTheHold() {
        for (value in listOf(-1f, -.37f, -.01f, 0f, .01f, .5f, 1f)) {
            assertEquals(value, heldValue(rawValue(value, 0f, .01f), 0f, .01f), 1e-6f)
        }
    }

    @Test
    fun withoutAHoldTheScaleShowsItsPosition() {
        assertEquals(.42f, heldValue(raw = .42f, neutral = 0f, hold = 0f), 1e-6f)
        assertEquals(.42f, rawValue(.42f, 0f, 0f), 1e-6f)
    }
}
