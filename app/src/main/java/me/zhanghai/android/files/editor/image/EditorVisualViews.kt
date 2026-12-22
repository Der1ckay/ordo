/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.ShapeAppearanceModel
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import me.zhanghai.android.files.util.getColorByAttr

/** A fixed-width Looks item whose picture, outline and label are independent of button icon tinting. */
class LookTileView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    private val density = resources.displayMetrics.density
    private val selectedColor = context.getColorByAttr(androidx.appcompat.R.attr.colorPrimary)
    private val outlineColor = MaterialColors.getColor(
        this, com.google.android.material.R.attr.colorOutline, selectedColor
    )
    private val previewCard = MaterialCardView(context).apply {
        radius = dp(10).toFloat()
        cardElevation = 0f
        strokeColor = outlineColor
        strokeWidth = dp(1).coerceAtLeast(1)
        setCardBackgroundColor(MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorSurfaceVariant, Color.DKGRAY
        ))
    }
    private val image = ShapeableImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        shapeAppearanceModel = ShapeAppearanceModel.builder().setAllCornerSizes(dp(10).toFloat()).build()
    }
    private val label = TextView(context).apply {
        gravity = Gravity.CENTER
        maxLines = 2
        ellipsize = null
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setTextColor(context.getColorByAttr(android.R.attr.textColorPrimary))
    }

    var lookSelected: Boolean = false
        set(value) {
            field = value
            isSelected = value
            previewCard.strokeColor = if (value) selectedColor else outlineColor
            previewCard.strokeWidth = dp(if (value) 2 else 1).coerceAtLeast(1)
        }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        isClickable = true
        isFocusable = true
        minimumHeight = dp(100)
        val selectable = context.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
        background = selectable.getDrawable(0)
        selectable.recycle()
        previewCard.addView(image, LayoutParams(dp(60), dp(60)))
        addView(previewCard, LayoutParams(dp(60), dp(60)))
        addView(label, LayoutParams(LayoutParams.MATCH_PARENT, dp(36)))
    }

    fun bind(text: CharSequence, bitmap: Bitmap?, placeholder: Drawable? = null) {
        label.text = text
        image.setImageBitmap(bitmap)
        if (bitmap == null) image.setImageDrawable(placeholder)
        image.imageTintList = if (bitmap == null && placeholder != null) {
            ColorStateList.valueOf(selectedColor)
        } else null
        contentDescription = text
    }

    override fun onInitializeAccessibilityNodeInfo(info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = Button::class.java.name
        info.isSelected = lookSelected
    }

    private fun dp(value: Int) = (value * density).toInt()
}

class HslColorSwatchView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    var swatchColor = Color.WHITE
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val selectedColor = context.getColorByAttr(androidx.appcompat.R.attr.colorPrimary)

    init {
        isClickable = true
        isFocusable = true
        val attributes = context.obtainStyledAttributes(
            intArrayOf(android.R.attr.selectableItemBackgroundBorderless)
        )
        background = attributes.getDrawable(0)
        attributes.recycle()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val centerX = width / 2f
        val centerY = height / 2f
        paint.style = Paint.Style.FILL
        paint.color = swatchColor
        canvas.drawCircle(centerX, centerY, 20 * density, paint)
        if (isSelected) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2 * density
            paint.color = selectedColor
            canvas.drawCircle(centerX, centerY, 23 * density, paint)
        }
    }

    override fun onInitializeAccessibilityNodeInfo(info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = Button::class.java.name
        info.isSelected = isSelected
    }
}

class CropOverlayView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var crop = NormalizedCrop(0f, 0f, 1f, 1f); set(value) { field = value; invalidate() }
    var onCropChanged: ((NormalizedCrop, Boolean) -> Unit)? = null

    /** Where the picture is actually drawn inside the preview. Empty means the whole view. */
    var imageBounds = RectF(); set(value) { field = RectF(value); invalidate() }

    private val density = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 1.5f * density }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66ffffff; style = Paint.Style.STROKE; strokeWidth = density }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 4 * density; strokeCap = Paint.Cap.ROUND
    }
    private val shade = Paint().apply { color = 0x99000000.toInt() }
    private var corner = -1
    val isDragging: Boolean get() = corner >= 0
    private val touchSlack = 32 * density
    private val handleLength = 22 * density

    override fun onDraw(canvas: Canvas) {
        val r = rect()
        canvas.drawRect(0f, 0f, width.toFloat(), r.top, shade); canvas.drawRect(0f, r.bottom, width.toFloat(), height.toFloat(), shade)
        canvas.drawRect(0f, r.top, r.left, r.bottom, shade); canvas.drawRect(r.right, r.top, width.toFloat(), r.bottom, shade)
        canvas.drawRect(r, line)
        val thirdX = r.width() / 3; val thirdY = r.height() / 3
        for (i in 1..2) { canvas.drawLine(r.left + thirdX * i, r.top, r.left + thirdX * i, r.bottom, grid); canvas.drawLine(r.left, r.top + thirdY * i, r.right, r.top + thirdY * i, grid) }
        // Brackets rather than dots: they show which corner is grabbed even over a bright picture.
        val arm = min(handleLength, min(r.width(), r.height()) / 3f)
        val inset = handlePaint.strokeWidth / 2
        corners(r).forEachIndexed { index, (x, y) ->
            val towardsRight = if (index == 0 || index == 3) 1f else -1f
            val towardsBottom = if (index <= 1) 1f else -1f
            val cornerX = x + towardsRight * inset
            val cornerY = y + towardsBottom * inset
            canvas.drawLine(cornerX, cornerY, cornerX + towardsRight * arm, cornerY, handlePaint)
            canvas.drawLine(cornerX, cornerY, cornerX, cornerY + towardsBottom * arm, handlePaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                corner = corners(rect()).indexOfFirst { abs(event.x - it.first) <= touchSlack && abs(event.y - it.second) <= touchSlack }
                if (corner < 0) return false
                parent.requestDisallowInterceptTouchEvent(true); return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (corner < 0) return false
                val bounds = bounds()
                crop = moveCropCorner(
                    crop, corner,
                    cropFractionForPosition(event.x, bounds.left, bounds.width()),
                    cropFractionForPosition(event.y, bounds.top, bounds.height())
                )
                onCropChanged?.invoke(crop, false); return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (corner >= 0) onCropChanged?.invoke(crop, true)
                corner = -1; return true
            }
        }
        return false
    }

    private fun corners(r: RectF) = listOf(r.left to r.top, r.right to r.top, r.right to r.bottom, r.left to r.bottom)

    private fun bounds() =
        if (imageBounds.isEmpty) RectF(0f, 0f, width.toFloat(), height.toFloat()) else imageBounds

    private fun rect(): RectF {
        val b = bounds()
        return RectF(
            b.left + crop.left * b.width(), b.top + crop.top * b.height(),
            b.left + crop.right * b.width(), b.top + crop.bottom * b.height()
        )
    }
}

/** Mask editor aligned to the actual displayed picture, including its letterbox. */
class LocalMaskOverlayView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    var mask: Mask? = null; set(value) { field = value; invalidate() }
    var imageBounds = RectF(); set(value) { field = RectF(value); invalidate() }
    var showMask = true; set(value) { field = value; invalidate() }
    var brushSize = .15f
    var brushSoftness = .5f
    var brushErase = false
    /** Maximum points allowed in this mask after accounting for every other brush mask in the recipe. */
    var brushPointBudget = MAX_BRUSH_POINTS_TOTAL
    var maximumBrushStrokes = MAX_BRUSH_STROKES
    var onBrushPointBudgetReached: (() -> Unit)? = null
    var onBrushStrokeLimitReached: (() -> Unit)? = null
    var onMaskChanged: ((Mask, Boolean) -> Unit)? = null
    var onPanZoom: ((scale: Float, focusX: Float, focusY: Float, dx: Float, dy: Float) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MASK_COLOR; style = Paint.Style.FILL; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 2f * density
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.FILL
    }
    private val workingPoints = mutableListOf<MaskPoint>()
    private var activeHandle = -1
    private var handleBlocked = false
    private var handleStarted = false
    private var downTime = 0L
    private var down = PointF()
    private var multiTouch = false
    private var previousSpan = 0f
    private var previousFocus = PointF()
    private var brushBlocked = false
    private var budgetHintShown = false
    private val touchSlop = 10f * density
    private val handleRadius = 7f * density

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bounds = bounds()
        val current = mask ?: return
        if (showMask || current is BrushMask && workingPoints.isNotEmpty()) {
            canvas.save()
            canvas.clipRect(bounds)
            when (current) {
                is LinearGradientMask -> drawLinearMask(canvas, current, bounds)
                is RadialGradientMask -> drawRadialMask(canvas, current, bounds)
                is BrushMask -> drawBrushMask(canvas, if (showMask) current else BrushMask(), bounds)
                WholePictureMask -> Unit
            }
            canvas.restore()
        }
        when (current) {
            is LinearGradientMask -> drawLineHandles(canvas, current, bounds)
            is RadialGradientMask -> drawRadialHandles(canvas, current, bounds)
            is BrushMask, WholePictureMask -> Unit
        }
    }

    private fun drawLinearMask(canvas: Canvas, value: LinearGradientMask, bounds: RectF) {
        val start = point(value.start, bounds); val end = point(value.end, bounds)
        overlayPaint.shader = android.graphics.LinearGradient(
            start.x, start.y, end.x, end.y, MASK_COLOR, Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        canvas.drawRect(bounds, overlayPaint)
        overlayPaint.shader = null
    }

    private fun drawRadialMask(canvas: Canvas, value: RadialGradientMask, bounds: RectF) {
        val center = point(value.center, bounds)
        val radiusX = value.radiusX * bounds.width()
        val radiusY = value.radiusY * bounds.height()
        canvas.save()
        canvas.rotate(value.rotationDegrees, center.x, center.y)
        canvas.scale(1f, radiusY / radiusX, center.x, center.y)
        val inner = (1f - value.feather).coerceIn(0f, 1f)
        val colors = if (value.invert) intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, MASK_COLOR)
            else intArrayOf(MASK_COLOR, MASK_COLOR, Color.TRANSPARENT)
        overlayPaint.shader = android.graphics.RadialGradient(
            center.x, center.y, radiusX.coerceAtLeast(1f), colors,
            floatArrayOf(0f, inner.coerceIn(.0001f, .9999f), 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(bounds, overlayPaint)
        overlayPaint.shader = null
        canvas.restore()
    }

    private fun drawBrushMask(canvas: Canvas, value: BrushMask, bounds: RectF) {
        val layer = canvas.saveLayer(bounds, null)
        val strokes = workingStroke()?.let { value.strokes + it } ?: value.strokes
        strokes.forEach { stroke ->
            val radius = stroke.size * min(bounds.width(), bounds.height()) / 2f
            val blur = radius * stroke.softness / 2f
            overlayPaint.maskFilter = blur.takeIf { it > 0f }?.let {
                android.graphics.BlurMaskFilter(it, android.graphics.BlurMaskFilter.Blur.NORMAL)
            }
            overlayPaint.strokeWidth = (radius - blur) * 2f
            overlayPaint.style = Paint.Style.STROKE
            overlayPaint.color = if (stroke.erase) Color.TRANSPARENT else MASK_COLOR
            overlayPaint.xfermode = if (stroke.erase) {
                android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
            } else null
            val path = Path()
            stroke.points.forEachIndexed { index, maskPoint ->
                val p = point(maskPoint, bounds)
                if (index == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            canvas.drawPath(path, overlayPaint)
            if (stroke.points.size == 1) {
                overlayPaint.style = Paint.Style.FILL
                val p = point(stroke.points[0], bounds)
                canvas.drawCircle(p.x, p.y, radius - blur, overlayPaint)
            }
        }
        overlayPaint.xfermode = null; overlayPaint.maskFilter = null
        overlayPaint.style = Paint.Style.FILL; overlayPaint.color = MASK_COLOR
        canvas.restoreToCount(layer)
    }

    private fun drawLineHandles(canvas: Canvas, value: LinearGradientMask, bounds: RectF) {
        val first = point(value.start, bounds); val second = point(value.end, bounds)
        canvas.drawLine(first.x, first.y, second.x, second.y, linePaint)
        drawHandle(canvas, first); drawHandle(canvas, second)
    }

    private fun drawRadialHandles(canvas: Canvas, value: RadialGradientMask, bounds: RectF) {
        val center = point(value.center, bounds)
        val radians = Math.toRadians(value.rotationDegrees.toDouble())
        val x = PointF(
            center.x + cos(radians).toFloat() * value.radiusX * bounds.width(),
            center.y + sin(radians).toFloat() * value.radiusX * bounds.width()
        )
        val y = PointF(
            center.x - sin(radians).toFloat() * value.radiusY * bounds.height(),
            center.y + cos(radians).toFloat() * value.radiusY * bounds.height()
        )
        // The ellipse shows where the area ends, a dashed inner one where the full effect starts; a dark halo under
        // each keeps the outline visible on bright skies and façades.
        val radiusX = value.radiusX * bounds.width()
        val radiusY = value.radiusY * bounds.height()
        val inner = (1f - value.feather).coerceIn(0f, 1f)
        canvas.save()
        canvas.rotate(value.rotationDegrees, center.x, center.y)
        val outer = RectF(center.x - radiusX, center.y - radiusY, center.x + radiusX, center.y + radiusY)
        canvas.drawOval(outer, haloPaint)
        canvas.drawOval(outer, outlinePaint)
        if (inner in .05f..0.95f) {
            val core = RectF(center.x - radiusX * inner, center.y - radiusY * inner,
                center.x + radiusX * inner, center.y + radiusY * inner)
            canvas.drawOval(core, haloPaint)
            canvas.drawOval(core, dashedOutlinePaint)
        }
        canvas.restore()
        canvas.drawLine(center.x, center.y, x.x, x.y, linePaint)
        canvas.drawLine(center.x, center.y, y.x, y.y, linePaint)
        drawHandle(canvas, center); drawHandle(canvas, x); drawHandle(canvas, y)
    }

    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.5f * density; color = Color.WHITE
    }
    private val dashedOutlinePaint = Paint(outlinePaint).apply {
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(6f * density, 4f * density), 0f)
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 3.5f * density; color = 0x66000000
    }

    private fun drawHandle(canvas: Canvas, point: PointF) {
        canvas.drawCircle(point.x, point.y, handleRadius + 2f * density, linePaint)
        canvas.drawCircle(point.x, point.y, handleRadius, handlePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val current = mask ?: return false
        val bounds = bounds()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                multiTouch = false; downTime = event.eventTime; down = PointF(event.x, event.y)
                handleBlocked = false; handleStarted = false
                if (!bounds.contains(event.x, event.y)) return false
                if (current is BrushMask) {
                    if (current.strokes.size >= maximumBrushStrokes) {
                        onBrushStrokeLimitReached?.invoke()
                        return true
                    }
                    brushBlocked = current.pointCount() >= brushPointBudget
                    budgetHintShown = false
                    if (brushBlocked) {
                        showBrushBudgetHint()
                        return true
                    }
                    workingPoints.clear(); workingPoints += fraction(event.x, event.y, bounds)
                } else activeHandle = nearestHandle(event.x, event.y, current, bounds)
                parent.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                multiTouch = true; workingPoints.clear(); activeHandle = -1
                previousSpan = pointerSpan(event)
                previousFocus = pointerFocus(event)
                parent.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2 && multiTouch) {
                    val focus = pointerFocus(event)
                    val span = pointerSpan(event)
                    val scale = if (previousSpan > 0f) span / previousSpan else 1f
                    onPanZoom?.invoke(scale.coerceIn(.8f, 1.25f), focus.x, focus.y,
                        focus.x - previousFocus.x, focus.y - previousFocus.y)
                    previousSpan = span; previousFocus = focus
                    return true
                }
                if (event.pointerCount != 1 || multiTouch) return true
                if (current is BrushMask) {
                    if (brushBlocked) return true
                    val next = fraction(event.x, event.y, bounds)
                    val mayAdd = current.pointCount() + workingPoints.size < brushPointBudget &&
                        workingPoints.size < MAX_BRUSH_POINTS
                    if (!mayAdd) {
                        showBrushBudgetHint()
                    } else if (workingPoints.lastOrNull()?.let { previous ->
                            brushPointDistance(previous, next, bounds.width(), bounds.height()) >=
                                MIN_BRUSH_POINT_DISTANCE
                        } != false) {
                        workingPoints += next
                    }
                    invalidate(); return true
                }
                if (activeHandle < 0) return true
                val distanceFromDown = hypot(event.x - down.x, event.y - down.y)
                if (event.eventTime - downTime < RULER_HOLD_MILLIS) {
                    if (distanceFromDown >= touchSlop) handleBlocked = true
                    return true
                }
                if (!rulerMayStart(downTime, event.eventTime, handleBlocked) ||
                    distanceFromDown < touchSlop) return true
                if (!handleStarted) {
                    handleStarted = true
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                }
                val updated = moveHandle(current, activeHandle, fraction(event.x, event.y, bounds), bounds)
                mask = updated; onMaskChanged?.invoke(updated, false); return true
            }
            MotionEvent.ACTION_UP -> {
                if (!multiTouch && current is BrushMask && workingPoints.isNotEmpty()) {
                    val updated = current.copy(strokes = current.strokes + requireNotNull(workingStroke()))
                    workingPoints.clear(); mask = updated; onMaskChanged?.invoke(updated, true)
                } else if (!multiTouch && activeHandle >= 0 && mask != null) {
                    onMaskChanged?.invoke(mask!!, true)
                }
                activeHandle = -1; workingPoints.clear(); invalidate(); return true
            }
            MotionEvent.ACTION_CANCEL -> {
                activeHandle = -1; workingPoints.clear(); invalidate(); return true
            }
        }
        return false
    }

    private fun nearestHandle(x: Float, y: Float, value: Mask, bounds: RectF): Int {
        val handles = when (value) {
            is LinearGradientMask -> listOf(point(value.start, bounds), point(value.end, bounds))
            is RadialGradientMask -> {
                val center = point(value.center, bounds)
                val radians = Math.toRadians(value.rotationDegrees.toDouble())
                listOf(center, PointF(center.x + cos(radians).toFloat() * value.radiusX * bounds.width(), center.y + sin(radians).toFloat() * value.radiusX * bounds.width()),
                    PointF(center.x - sin(radians).toFloat() * value.radiusY * bounds.height(), center.y + cos(radians).toFloat() * value.radiusY * bounds.height()))
            }
            is BrushMask, WholePictureMask -> emptyList()
        }
        return handles.indices.minByOrNull { hypot(x - handles[it].x, y - handles[it].y) }
            ?.takeIf { hypot(x - handles[it].x, y - handles[it].y) <= 32f * density } ?: -1
    }

    private fun moveHandle(value: Mask, handle: Int, point: MaskPoint, bounds: RectF): Mask = when (value) {
        is LinearGradientMask -> {
            val updated = if (handle == 0) value.copy(start = point) else value.copy(end = point)
            updated.takeIf { it.start != it.end } ?: value
        }
        is RadialGradientMask -> if (handle == 0) value.copy(center = point) else {
            val center = this.point(value.center, bounds)
            val target = this.point(point, bounds)
            val dx = target.x - center.x; val dy = target.y - center.y
            if (handle == 1) value.copy(
                radiusX = (hypot(dx, dy) / bounds.width()).coerceIn(.01f, 1f),
                rotationDegrees = Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()).toFloat()
            ) else value.copy(radiusY = (hypot(dx, dy) / bounds.height()).coerceIn(.01f, 1f))
        }
        is BrushMask, WholePictureMask -> value
    }

    private fun workingStroke(): BrushStroke? = workingPoints.takeIf { it.isNotEmpty() }?.let {
        BrushStroke(it.toList(), brushSize, brushSoftness, brushErase)
    }
    private fun showBrushBudgetHint() {
        if (!budgetHintShown) {
            budgetHintShown = true
            onBrushPointBudgetReached?.invoke()
        }
    }
    private fun bounds() = if (imageBounds.isEmpty) RectF(0f, 0f, width.toFloat(), height.toFloat()) else imageBounds
    private fun point(value: MaskPoint, bounds: RectF) = PointF(bounds.left + value.x * bounds.width(), bounds.top + value.y * bounds.height())
    private fun fraction(x: Float, y: Float, bounds: RectF) = MaskPoint(
        ((x - bounds.left) / bounds.width()).coerceIn(0f, 1f),
        ((y - bounds.top) / bounds.height()).coerceIn(0f, 1f)
    )
    private fun pointerFocus(event: MotionEvent) = PointF(
        (event.getX(0) + event.getX(1)) / 2f, (event.getY(0) + event.getY(1)) / 2f
    )
    private fun pointerSpan(event: MotionEvent) = hypot(
        event.getX(0) - event.getX(1), event.getY(0) - event.getY(1)
    )

    private companion object { const val MASK_COLOR = 0x66ff0000 }
}

class CurveEditorView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var points: List<CurvePoint> = IDENTITY_CURVE; set(value) { field = value; invalidate() }
    var onPointsChanged: ((List<CurvePoint>, Boolean) -> Unit)? = null
    var curveColor: Int = Color.WHITE; set(value) { field = value; invalidate() }

    /** The colour the grid, the frame and the identity diagonal are drawn from, at low alpha. */
    var lineColor: Int = Color.WHITE; set(value) { field = value; invalidate() }

    private val density = resources.displayMetrics.density
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = density }
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = density }
    private val identity = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = density }
    private val curve = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * density; strokeCap = Paint.Cap.ROUND }
    private val point = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var active = -1
    private var downAt = 0L
    private val radius get() = 20 * density
    private val plot = RectF()

    /** A square plot, as tall as it is wide and never taller than what is left above the tool bar. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val limit = (MAXIMUM_SIDE_DP * density).toInt()
        val available = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) limit
            else min(limit, MeasureSpec.getSize(heightMeasureSpec))
        setMeasuredDimension(width, min(width, available).coerceAtLeast(0))
    }

    override fun onDraw(canvas: Canvas) {
        updatePlot()
        grid.color = lineColor and 0xffffff or (0x22 shl 24)
        frame.color = lineColor and 0xffffff or (0x44 shl 24)
        identity.color = lineColor and 0xffffff or (0x33 shl 24)
        curve.color = curveColor
        point.color = curveColor
        for (i in 1..3) {
            val x = plot.left + plot.width() * i / 4f; val y = plot.top + plot.height() * i / 4f
            canvas.drawLine(x, plot.top, x, plot.bottom, grid); canvas.drawLine(plot.left, y, plot.right, y, grid)
        }
        canvas.drawRect(plot, frame)
        canvas.drawLine(plot.left, plot.bottom, plot.right, plot.top, identity)
        for (i in 0 until points.lastIndex) {
            canvas.drawLine(xOf(points[i]), yOf(points[i]), xOf(points[i + 1]), yOf(points[i + 1]), curve)
        }
        points.forEach { canvas.drawCircle(xOf(it), yOf(it), 5 * density, point) }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        updatePlot()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                active = nearest(event.x, event.y)
                if (active < 0) {
                    val added = CurvePoint(fractionX(event.x).coerceIn(.01f, .99f), fractionY(event.y))
                    val candidate = (points + added).sortedBy { it.x }
                    if (candidate.zipWithNext().all { it.first.y <= it.second.y }) { points = candidate; active = points.indexOf(added); onPointsChanged?.invoke(points, false) }
                }
                downAt = SystemClock.uptimeMillis(); parent.requestDisallowInterceptTouchEvent(true); return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (active <= 0 || active >= points.lastIndex) return true
                val list = points.toMutableList()
                val before = list[active - 1]; val after = list[active + 1]
                list[active] = CurvePoint(fractionX(event.x).coerceIn(before.x + .01f, after.x - .01f), fractionY(event.y).coerceIn(before.y, after.y))
                points = list; onPointsChanged?.invoke(points, false); return true
            }
            MotionEvent.ACTION_UP -> {
                if (active in 1 until points.lastIndex && SystemClock.uptimeMillis() - downAt >= 500) points = points.toMutableList().also { it.removeAt(active) }
                onPointsChanged?.invoke(points, true); active = -1; return true
            }
            MotionEvent.ACTION_CANCEL -> { active = -1; return true }
        }
        return false
    }

    private fun updatePlot() {
        val side = (min(width, height) - 2 * INSET_DP * density).coerceAtLeast(0f)
        val left = (width - side) / 2f
        val top = (height - side) / 2f
        plot.set(left, top, left + side, top + side)
    }

    private fun xOf(p: CurvePoint) = plot.left + p.x * plot.width()
    private fun yOf(p: CurvePoint) = plot.bottom - p.y * plot.height()
    private fun fractionX(x: Float) = if (plot.width() <= 0f) 0f else ((x - plot.left) / plot.width()).coerceIn(0f, 1f)
    private fun fractionY(y: Float) = if (plot.height() <= 0f) 0f else ((plot.bottom - y) / plot.height()).coerceIn(0f, 1f)

    private fun nearest(x: Float, y: Float): Int = points.indices.minByOrNull { i -> abs(xOf(points[i]) - x) + abs(yOf(points[i]) - y) }?.takeIf { i -> abs(xOf(points[i]) - x) <= radius && abs(yOf(points[i]) - y) <= radius } ?: -1

    private companion object {
        const val MAXIMUM_SIDE_DP = 240
        const val INSET_DP = 8
    }
}
