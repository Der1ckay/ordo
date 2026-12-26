/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.video

import kotlin.math.abs

/**
 * Which swipe a finger on the picture makes, without Android in it (unit-tested). A swipe only starts after twice the
 * touch slop, and only along a clear axis: |dy| > 2·|dx| is vertical (left half brightness, right half volume),
 * Horizontal movement never changes playback position. Anything in between stays undecided, so a sloppy tap or diagonal does nothing.
 * A touch that started in the system's gesture areas never becomes one ([down] with `allowed` false).
 */
internal class VideoGestures(private val slopPx: Float) {
    enum class Mode { NONE, PENDING, BRIGHTNESS, VOLUME }

    var mode = Mode.NONE
        private set
    private var startX = 0f
    private var startY = 0f

    fun down(x: Float, y: Float, allowed: Boolean) {
        startX = x
        startY = y
        mode = if (allowed) Mode.PENDING else Mode.NONE
    }

    /** The mode after this move; once decided it stays until the finger lifts. */
    fun move(x: Float, y: Float, width: Int): Mode {
        if (mode != Mode.PENDING) return mode
        val dx = abs(x - startX)
        val dy = abs(y - startY)
        mode = when {
            dy > 2 * slopPx && dy > 2 * dx -> if (startX < width / 2f) Mode.BRIGHTNESS else Mode.VOLUME
            else -> Mode.PENDING
        }
        return mode
    }

    fun dx(x: Float): Float = x - startX

    fun dy(y: Float): Float = y - startY

    fun cancel() {
        mode = Mode.NONE
    }

    companion object {
        // A sweep over 60 % of the height goes from 0 to 100 %.
        const val LEVEL_FULL_HEIGHT_FRACTION = 0.6f

        /**
         * The volume step after a vertical swipe of [dyPx] from where it started: always measured from the start, so
         * a finger back at its starting point (also in one big jump) is the starting volume again.
         */
        fun volumeIndex(startIndex: Int, maxIndex: Int, dyPx: Float, heightPx: Int): Int {
            if (maxIndex <= 0) return 0
            val start = startIndex.coerceIn(0, maxIndex).toFloat() / maxIndex
            return kotlin.math.round(levelAfter(start, dyPx, heightPx) * maxIndex).toInt().coerceIn(0, maxIndex)
        }

        /** Brightness or volume (0..1) after a vertical swipe of [dyPx] (up is negative, so up raises it). */
        fun levelAfter(start: Float, dyPx: Float, heightPx: Int): Float {
            if (heightPx <= 0) return start
            return (start - dyPx / (heightPx * LEVEL_FULL_HEIGHT_FRACTION)).coerceIn(0f, 1f)
        }
    }
}
