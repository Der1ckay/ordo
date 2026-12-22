/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.audio

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import com.google.android.material.slider.WavySlider
import kotlin.math.hypot

/**
 * The player's wavy seek bar. A quick tap (finger down and up inside the touch slop, before [HOLD_MS]) seeks to where
 * it lifted: the slider hears that press and that lift, so it reports them as a drag (start, a change from the user,
 * stop) and the player commits the seek once. The x is this view's own, which the slider mirrors in a right-to-left
 * layout. A scroll or a swipe that starts on the bar never seeks. Only a finger held still for [HOLD_MS] grabs it
 * (haptic tick, the thumb widens, the time bubble appears at the finger), and from then on it drags until the finger
 * lifts. Accessibility actions and keys still step it as usual.
 */
class PlayerSeekSlider @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = com.google.android.material.R.attr.sliderStyle
) : WavySlider(context, attrs, defStyleAttr) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var waiting = false
    private var grabbed = false
    private var restWidth = 0

    private val grab = Runnable {
        if (!waiting) return@Runnable
        waiting = false
        grabbed = true
        parent?.requestDisallowInterceptTouchEvent(true)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        // The handle widens while it is held, so the hold visibly took (review panel 18.11.2026).
        restWidth = thumbWidth
        thumbWidth = restWidth * GRABBED_WIDTH_FACTOR
        // The slider waits for a touch-slop move inside a scrolling parent; a synthetic press just beside the finger
        // and a move onto it start the drag at once, with the value under the finger.
        val now = SystemClock.uptimeMillis()
        val startX = if (lastX - 2 * touchSlop >= 0) lastX - 2 * touchSlop else lastX + 2 * touchSlop
        forward(now, MotionEvent.ACTION_DOWN, startX)
        forward(now, MotionEvent.ACTION_MOVE, lastX)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastX = event.x
                lastY = event.y
                grabbed = false
                waiting = true
                postDelayed(grab, HOLD_MS)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                lastX = event.x
                lastY = event.y
                if (grabbed) return super.onTouchEvent(event)
                // Moving before the hold is over is a scroll or a swipe, never a seek.
                if (waiting && movedPastSlop(hypot(event.x - downX, event.y - downY), touchSlop)) cancelHold()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val tap = isCleanTap(
                    event.actionMasked, waiting, hypot(event.x - downX, event.y - downY), touchSlop
                )
                cancelHold()
                if (tap) {
                    // Same report as a drag, and over before the next draw: a preview opened on the change is closed
                    // on the stop, and the player seeks once from the stop. Both events sit on the lift, so a finger
                    // that wandered inside the slop still lands where it came up.
                    val down = MotionEvent.obtain(
                        event.downTime, event.downTime, MotionEvent.ACTION_DOWN, event.x, event.y, event.metaState
                    )
                    super.onTouchEvent(down)
                    down.recycle()
                    return super.onTouchEvent(event)
                }
                if (!grabbed) return true
                grabbed = false
                thumbWidth = restWidth
                // A finger that never moved after the grab leaves where it was grabbed; that was deliberate too.
                return super.onTouchEvent(event)
            }
        }
        return if (grabbed) super.onTouchEvent(event) else true
    }

    override fun onDetachedFromWindow() {
        cancelHold()
        super.onDetachedFromWindow()
    }

    private fun cancelHold() {
        waiting = false
        removeCallbacks(grab)
    }

    private fun forward(time: Long, action: Int, x: Float) {
        val event = MotionEvent.obtain(time, time, action, x, lastY, 0)
        super.onTouchEvent(event)
        event.recycle()
    }

    /** Whether a finger currently holds the bar (the player then stops moving it with the music). */
    val isGrabbed: Boolean
        get() = grabbed

    companion object {
        const val HOLD_MS = 150L
        private const val GRABBED_WIDTH_FACTOR = 2
    }
}

/** A move before the hold is a scroll or a swipe once it leaves the touch slop. The same edge as the view uses. */
internal fun movedPastSlop(distancePx: Float, touchSlopPx: Int): Boolean = distancePx > touchSlopPx

/**
 * A clean tap: the hold has not fired, the finger is still inside the slop, and it lifted (a cancel is never a seek).
 */
internal fun isCleanTap(action: Int, waitingForHold: Boolean, distancePx: Float, touchSlopPx: Int): Boolean =
    action == MotionEvent.ACTION_UP && waitingForHold && !movedPastSlop(distancePx, touchSlopPx)
