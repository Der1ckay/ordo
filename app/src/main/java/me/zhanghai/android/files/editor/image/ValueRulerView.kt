/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.OverScroller
import androidx.core.graphics.withTranslation
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sign
import me.zhanghai.android.files.util.getColorByAttr

/**
 * A fixed-mark value ruler: a drag along the scale scrolls it under the mark, one step per [STEP_DP], following the
 * finger without jumps; a flick runs on and settles on a step; the neutral value holds briefly. −/+ step it too. Upright ([vertical])
 * it stands beside the picture in a side panel; the scale then runs upwards, so it is drawn and read rotated.
 */
class ValueRulerView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    var minimum = -1f
    var maximum = 1f
    var step = 0.1f
    var neutral = 0f
    private var current = 0f
    var value: Float
        get() = current
        set(newValue) {
            // Set from outside (−/+, another slider chosen): a running flick ends first, on the old slider.
            if (!active && !notifying) settle()
            assign(newValue)
        }
    var vertical = false
        set(newValue) {
            if (field == newValue) return
            field = newValue
            requestLayout()
            invalidate()
        }
    var valueLabel: (Float) -> String = { String.format("%+.1f", it) }
    var onValueChanged: ((Float, Boolean) -> Unit)? = null

    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = resources.displayMetrics.density }
    private val outsidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = resources.displayMetrics.density }
    private val majorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1.5f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
    }
    private val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 3 * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
    }
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var active = false
    private var notifying = false
    /** The scale's exact position while dragged or flicked, with the neutral hold; NaN at rest (then [value]). */
    private var raw = Float.NaN
    private val scroller = OverScroller(context)
    private var velocityTracker: VelocityTracker? = null
    private val minimumFling = ViewConfiguration.get(context).scaledMinimumFlingVelocity
    private val maximumFling = ViewConfiguration.get(context).scaledMaximumFlingVelocity
    private val pixelsPerStep = STEP_DP * resources.displayMetrics.density
    private var settling = false
    private var releasedToParent = false
    private var lastTap = 0L

    init {
        minimumHeight = (64 * resources.displayMetrics.density).roundToInt()
        isFocusable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        updateAccessibility()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val tickColor = context.getColorByAttr(android.R.attr.textColorSecondary)
        // Minor marks stay quiet so that every fifth mark and the centre read at a glance.
        tickPaint.color = tickColor and 0xffffff or (0x66 shl 24)
        // Beyond the range the scale continues faintly, so the ruler never looks cut off at an end.
        outsidePaint.color = tickColor and 0xffffff or (0x26 shl 24)
        majorPaint.color = tickColor
        markPaint.color = context.getColorByAttr(androidx.appcompat.R.attr.colorPrimary)
        // Upright, the canvas turns a quarter: the scale's length is the view's height and higher values lie above.
        if (vertical) {
            canvas.save()
            canvas.translate(0f, height.toFloat())
            canvas.rotate(-90f)
        }
        val length = if (vertical) height else width
        val height = if (vertical) width else height
        val centre = length / 2f
        // The scale sits at its exact position, between steps while it moves, so it follows the finger smoothly.
        val shown = if (raw.isNaN()) value else heldValue(raw, neutral, holdWidth()).coerceIn(minimum, maximum)
        val position = shown / step
        val centreStep = floor(position).toInt()
        canvas.withTranslation(centre, 0f) {
            val count = (length / pixelsPerStep / 2).toInt() + 2
            for (offset in -count..count) {
                val tickValue = (centreStep + offset) * step
                val major = (centreStep + offset) % 5 == 0
                val x = (centreStep + offset - position) * pixelsPerStep
                if (tickValue < minimum - step / 2 || tickValue > maximum + step / 2) {
                    drawLine(x, height * .48f, x, height * .66f, outsidePaint)
                } else if (abs(tickValue - neutral) < step / 2 && minimum < 0f && maximum > 0f) {
                    // The neutral point of a two-sided value: a dot above it, so +60 reads as "60 right of zero".
                    drawLine(x, height * .34f, x, height * .74f, majorPaint)
                    drawCircle(x, height * .22f, 2.5f * resources.displayMetrics.density, majorPaint)
                } else if (major) drawLine(x, height * .34f, x, height * .74f, majorPaint)
                else drawLine(x, height * .48f, x, height * .66f, tickPaint)
            }
            drawLine(0f, height * .16f, 0f, height * .84f, markPaint)
        }
        if (vertical) canvas.restore()
    }

    /** Position along the scale in the turned frame: upright, moving the finger down reads like moving it left. */
    private fun along(event: MotionEvent) = if (vertical) height - event.y else event.x

    private fun across(event: MotionEvent) = if (vertical) event.x else event.y

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // A touch stops a running flick where it is.
                settle()
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
                parent.requestDisallowInterceptTouchEvent(false)
                isPressed = true
                active = false
                releasedToParent = false
                downX = along(event)
                downY = across(event)
                lastX = along(event)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (releasedToParent) return false
                velocityTracker?.addMovement(event)
                if (!active) {
                    val dx = abs(along(event) - downX)
                    val dy = abs(across(event) - downY)
                    // Axis lock: a move mostly across the scale belongs to the panel, one along it drags the scale.
                    if (dy > slop && dy > dx) {
                        releasedToParent = true
                        isPressed = false
                        return false
                    }
                    if (dx > slop) {
                        active = true
                        // Count from the touch-down point, so a quick flick with few move events still moves the scale.
                        lastX = downX
                        raw = rawValue(value, neutral, holdWidth())
                        parent.requestDisallowInterceptTouchEvent(true)
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                }
                if (active) {
                    moveTo(raw + (lastX - along(event)) / pixelsPerStep * step)
                    lastX = along(event)
                }
                return active
            }
            MotionEvent.ACTION_UP -> {
                val wasActive = active
                active = false
                isPressed = false
                if (wasActive) {
                    val tracker = velocityTracker
                    tracker?.addMovement(event)
                    tracker?.computeCurrentVelocity(1000, maximumFling.toFloat())
                    // The finger's speed along the scale (upright: upwards is along); the scale runs the other way.
                    val velocity = if (tracker == null) 0f else if (vertical) -tracker.yVelocity else tracker.xVelocity
                    tracker?.recycle()
                    velocityTracker = null
                    if (abs(velocity) > minimumFling) fling(-velocity) else snap()
                } else if (!releasedToParent) {
                    if (event.eventTime - lastTap <= ViewConfiguration.getDoubleTapTimeout()) {
                        value = neutral
                        onValueChanged?.invoke(value, true)
                        lastTap = 0L
                    } else lastTap = event.eventTime
                    performClick()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (active) {
                    raw = Float.NaN
                    invalidate()
                    notify(true)
                }
                active = false
                isPressed = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()

    /** The neutral value holds for one step's width, but only on a scale that runs through it. */
    private fun holdWidth() = if (neutral > minimum && neutral < maximum) step else 0f

    /** Moves the scale to [newRaw]: the value follows to the nearest step, with a tick for each step passed. */
    private fun moveTo(newRaw: Float) {
        val hold = holdWidth()
        // At an end the scale stops: further pull is not stored, so turning back moves it at once.
        raw = newRaw.coerceIn(rawValue(minimum, neutral, hold), rawValue(maximum, neutral, hold))
        val old = value
        assign(heldValue(raw, neutral, hold))
        invalidate()
        if (old != value) {
            val stop = value == neutral || value == minimum || value == maximum
            performHapticFeedback(if (stop) HapticFeedbackConstants.CONTEXT_CLICK else HapticFeedbackConstants.CLOCK_TICK)
            notify(false)
        }
    }

    private fun fling(velocity: Float) {
        val hold = holdWidth()
        val start = (raw / step * pixelsPerStep).roundToInt()
        scroller.fling(
            start, 0, velocity.roundToInt(), 0, (rawValue(minimum, neutral, hold) / step * pixelsPerStep).toInt(),
            (rawValue(maximum, neutral, hold) / step * pixelsPerStep).toInt(), 0, 0
        )
        settling = false
        postInvalidateOnAnimation()
    }

    /** Glides the scale onto the step it shows, then reports the value as final. */
    private fun snap() {
        val target = rawValue(value, neutral, holdWidth())
        val start = (raw / step * pixelsPerStep).roundToInt()
        val end = (target / step * pixelsPerStep).roundToInt()
        settling = true
        scroller.startScroll(start, 0, end - start, 0, SNAP_MILLIS)
        postInvalidateOnAnimation()
    }

    override fun computeScroll() {
        if (raw.isNaN() || active) return
        if (scroller.computeScrollOffset()) {
            moveTo(scroller.currX / pixelsPerStep * step)
            postInvalidateOnAnimation()
        } else if (!settling) snap()
        else finishMotion()
    }

    private fun finishMotion() {
        raw = Float.NaN
        settling = false
        invalidate()
        notify(true)
    }

    /** Ends a running flick at once, on the value it shows, as a final change. */
    private fun settle() {
        if (raw.isNaN() || active) return
        scroller.forceFinished(true)
        finishMotion()
    }

    override fun onDetachedFromWindow() {
        settle()
        super.onDetachedFromWindow()
    }

    private fun assign(newValue: Float) {
        val clamped = ((newValue / step).roundToInt() * step).coerceIn(minimum, maximum)
        if (current == clamped) return
        current = clamped
        updateAccessibility()
        invalidate()
    }

    private fun notify(final: Boolean) {
        notifying = true
        try {
            onValueChanged?.invoke(value, final)
        } finally {
            notifying = false
        }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.SeekBar"
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(
            AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT, minimum, maximum, value
        )
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean = when (action) {
        AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> adjust(step)
        AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> adjust(-step)
        else -> super.performAccessibilityAction(action, arguments)
    }

    private fun adjust(delta: Float): Boolean {
        val old = value
        value += delta
        if (old == value) return false
        onValueChanged?.invoke(value, true)
        announceForAccessibility(contentDescription)
        return true
    }

    private fun updateAccessibility() {
        stateDescription = valueLabel(value)
    }
}

/** The value a scale position shows: within [hold] of [neutral] it stays there, beyond it moves on without a gap. */
internal fun heldValue(raw: Float, neutral: Float, hold: Float): Float {
    val distance = raw - neutral
    return if (abs(distance) <= hold) neutral else raw - sign(distance) * hold
}

/** The scale position that shows [value]: the inverse of [heldValue], at the middle of the neutral hold. */
internal fun rawValue(value: Float, neutral: Float, hold: Float): Float {
    val distance = value - neutral
    return if (distance == 0f) neutral else value + sign(distance) * hold
}

/** Scale spacing: a fingertip moves one step at a time without effort, a flick crosses the range. */
internal const val STEP_DP = 10f

private const val SNAP_MILLIS = 150
