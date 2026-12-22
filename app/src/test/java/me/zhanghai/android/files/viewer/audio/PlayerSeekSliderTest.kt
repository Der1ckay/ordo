/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.audio

import android.view.MotionEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A clean tap seeks; a scroll or a swipe that starts on the bar does not. The view hands a tap to the slider as a
 * press and a lift at the same x, which is the drag report (start, change from the user, stop). That slider mirrors
 * x itself when the layout is right to left, so the tap lands on the same point a drag to there would.
 */
class PlayerSeekSliderTest {
    private val slop = 8

    @Test
    fun aLiftInsideTheSlopWhileWaitingIsATap() {
        assertTrue(isCleanTap(MotionEvent.ACTION_UP, waitingForHold = true, distancePx = 0f, slop))
        assertTrue(isCleanTap(MotionEvent.ACTION_UP, waitingForHold = true, distancePx = slop.toFloat(), slop))
    }

    @Test
    fun aMovePastTheSlopIsAScrollAndNotATap() {
        assertTrue(movedPastSlop(slop + 0.01f, slop))
        assertFalse(movedPastSlop(slop.toFloat(), slop))
        assertFalse(isCleanTap(MotionEvent.ACTION_UP, waitingForHold = true, distancePx = slop + 1f, slop))
        // The view clears the hold on that move, so the later lift is not waiting any more.
        assertFalse(isCleanTap(MotionEvent.ACTION_UP, waitingForHold = false, distancePx = 0f, slop))
    }

    @Test
    fun aCancelOrAMoveIsNeverATap() {
        assertFalse(isCleanTap(MotionEvent.ACTION_CANCEL, waitingForHold = true, distancePx = 0f, slop))
        assertFalse(isCleanTap(MotionEvent.ACTION_MOVE, waitingForHold = true, distancePx = 0f, slop))
        assertFalse(isCleanTap(MotionEvent.ACTION_DOWN, waitingForHold = true, distancePx = 0f, slop))
    }
}
