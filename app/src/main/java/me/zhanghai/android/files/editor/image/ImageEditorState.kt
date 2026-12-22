/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Pure state holder for the image editor. UI gestures bracket changes with [beginChange]/[endChange]. */
class ImageEditorState(
    initial: EditRecipe = EditRecipe(emptyList()),
    // Differs from [initial] when unsaved edits are restored after process death: they must stay "dirty".
    private val savedRecipe: EditRecipe = initial,
    // Heal spots and masks follow the picture content through geometry changes; a free turn depends on its shape.
    private val sourceSize: ImageSize = ImageSize(1, 1)
) {
    private val undo = ArrayDeque<EditRecipe>()
    private val redo = ArrayDeque<EditRecipe>()
    private var gestureStart: EditRecipe? = null
    private var geometryGestureBase: EditRecipe? = null

    var recipe: EditRecipe = initial
        private set

    val canUndo: Boolean get() = undo.isNotEmpty()
    val canRedo: Boolean get() = redo.isNotEmpty()
    val isDirty: Boolean get() = recipe != savedRecipe

    fun beginChange() {
        if (gestureStart == null) gestureStart = recipe
    }

    fun set(operation: EditOperation) {
        require(operation !is LocalAdjustmentOperation && operation !is HealOperation) {
            "Use spatial adjustment methods"
        }
        val before = recipe
        val key = operation.mergeKey()
        // The crop frame is drawn on the turned picture, so the crop runs after every quarter turn and flip.
        val operations = (if (operation.isGeometry()) cropAfterOrientation(recipe.operations) else recipe.operations)
            .toMutableList()
        val orientationBefore = orientationMatrix(operations)
        val index = operations.indexOfLast { it.mergeKey() == key }
        if (index >= 0) operations[index] = operation else {
            val insertion = if (operation.isGeometry()) {
                operations.indexOfFirst { !it.isGeometry() || it is CropOperation }
            } else {
                operations.indexOfFirst { it is LocalAdjustmentOperation }
            }
            if (insertion >= 0) operations.add(insertion, operation) else operations += operation
        }
        // A new turn or flip keeps the same picture area selected.
        val crop = operations.indexOfFirst { it is CropOperation }
        if (crop >= 0 && operation !is CropOperation) {
            val change = multiply(orientationMatrix(operations), transpose(orientationBefore))
            if (!change.contentEquals(IDENTITY)) operations[crop] = (operations[crop] as CropOperation).mapped(change)
        }
        var result: List<EditOperation> = operations
        if (operation.isGeometry()) {
            // Within a gesture spots map from its start, so a crop dragged across a spot and back keeps it.
            val base = geometryGestureBase?.takeIf { it.otherSteps() == before.otherSteps() } ?: before
            if (gestureStart != null) geometryGestureBase = base
            result = keepOnContent(base.operations, operations, sourceSize)
        }
        recipe = EditRecipe(result.filterNot(EditOperation::isNeutral))
        if (gestureStart == null && recipe != before) {
            undo += before
            redo.clear()
        }
    }

    /** Replaces several merged values while recording the result as one deliberate change. */
    fun setAll(operations: List<EditOperation>) {
        endChange()
        beginChange()
        operations.forEach(::set)
        endChange()
    }

    fun updateHeal(operation: HealOperation) {
        endChange()
        val before = recipe
        val withoutHeal = recipe.operations.filterNot { it is HealOperation }
        val geometry = withoutHeal.filter { it.isGeometry() }
        val remaining = withoutHeal.filterNot { it.isGeometry() }
        val operations = geometry + operation + remaining
        requireSafeLimits(operations)
        recipe = EditRecipe(operations)
        if (recipe != before) {
            undo += before
            redo.clear()
        }
    }

    fun addLocal(operation: LocalAdjustmentOperation): Int {
        endChange()
        require(recipe.operations.count { it is LocalAdjustmentOperation } < MAX_LOCAL_ADJUSTMENTS)
        val before = recipe
        val operations = recipe.operations + operation
        requireSafeLimits(operations)
        recipe = EditRecipe(operations)
        undo += before
        redo.clear()
        return recipe.operations.lastIndex
    }

    fun updateLocal(index: Int, operation: LocalAdjustmentOperation, final: Boolean = true) {
        require(recipe.operations.getOrNull(index) is LocalAdjustmentOperation)
        geometryGestureBase = null
        val before = recipe
        val grouped = gestureStart != null
        val operations = recipe.operations.toMutableList().also { it[index] = operation }
        requireSafeLimits(operations)
        recipe = EditRecipe(operations)
        if (!final && !grouped) gestureStart = before
        if (final && grouped) {
            endChange()
        } else if (final && recipe != before) {
            undo += before
            redo.clear()
        }
    }

    fun removeLocal(index: Int) {
        endChange()
        require(recipe.operations.getOrNull(index) is LocalAdjustmentOperation)
        val before = recipe
        recipe = EditRecipe(recipe.operations.filterIndexed { operationIndex, _ -> operationIndex != index })
        undo += before
        redo.clear()
    }

    /**
     * Moves the layer at [index] one place up the stack ([direction] 1, rendered later, so on top) or down (-1),
     * swapping it with its neighbouring layer; returns the layer's new index, or [index] when it is already at that end.
     */
    fun moveLocal(index: Int, direction: Int): Int {
        endChange()
        require(recipe.operations.getOrNull(index) is LocalAdjustmentOperation && (direction == 1 || direction == -1))
        val layers = recipe.operations.indices.filter { recipe.operations[it] is LocalAdjustmentOperation }
        val other = layers.getOrNull(layers.indexOf(index) + direction) ?: return index
        val before = recipe
        val operations = recipe.operations.toMutableList()
        operations[index] = operations[other].also { operations[other] = operations[index] }
        recipe = EditRecipe(operations)
        undo += before
        redo.clear()
        return other
    }

    /** Removes the operation with [type], recording the removal as one undoable change. */
    fun remove(type: String) {
        endChange()
        val before = recipe
        recipe = EditRecipe(recipe.operations.filterNot { it.type == type })
        if (recipe != before) {
            undo += before
            redo.clear()
        }
    }

    fun endChange() {
        geometryGestureBase = null
        val before = gestureStart ?: return
        gestureStart = null
        if (before != recipe) {
            undo += before
            redo.clear()
        }
    }

    fun undo(): Boolean {
        endChange()
        val previous = undo.removeLastOrNull() ?: return false
        redo += recipe
        recipe = previous
        return true
    }

    fun redo(): Boolean {
        endChange()
        val next = redo.removeLastOrNull() ?: return false
        undo += recipe
        recipe = next
        return true
    }

    fun reset() {
        endChange()
        if (recipe == EditRecipe(emptyList())) return
        undo += recipe
        redo.clear()
        recipe = EditRecipe(emptyList())
    }
}

private fun EditOperation.mergeKey(): String = type

/** Looks are previewed after every other edit, but never after the currently selected LUT. */
internal fun lookPreviewBaseRecipe(recipe: EditRecipe): EditRecipe =
    EditRecipe(recipe.operations.filterNot { it is LutOperation })

internal fun EditOperation.isNeutral(): Boolean = when (this) {
    is ExposureOperation -> ev == 0f
    is ContrastOperation -> factor == 1f
    is WhiteBalanceOperation -> temperature == 0f && tint == 0f
    is LevelsOperation -> black.all { it == 0f } && white.all { it == 1f } && gamma.all { it == 1f }
    is CurvesOperation -> master == IDENTITY_CURVE && red == IDENTITY_CURVE && green == IDENTITY_CURVE && blue == IDENTITY_CURVE
    is HslOperation -> ranges.all { it == HslAdjustment() }
    is VibranceSaturationOperation -> vibrance == 0f && saturation == 0f
    is LutOperation -> strength == 0f
    is ToneOperation -> isIdentity
    is VignetteOperation -> amount == 0f
    is GrainOperation -> amount == 0f
    is SharpenOperation -> amount == 0f
    is NoiseReductionOperation -> isIdentity
    is ColorGradingOperation -> isIdentity
    is LocalContrastOperation -> isIdentity
    is LocalAdjustmentOperation -> false
    is HealOperation -> strokes.isEmpty()
    is RotateOperation -> quarterTurns % 4 == 0 && angleDegrees == 0f
    is FlipOperation -> !horizontal && !vertical
    is CropOperation, is UnknownOperation -> false
}

internal fun EditOperation.isGeometry(): Boolean =
    this is CropOperation || this is RotateOperation || this is FlipOperation

/** [operations] with a crop moved behind the turns and flips that directly follow it, selecting the same area. */
private fun cropAfterOrientation(operations: List<EditOperation>): List<EditOperation> {
    val crop = operations.indexOfFirst { it is CropOperation }
    if (crop < 0) return operations
    var end = crop + 1
    while (end < operations.size && operations[end].isGeometry()) end++
    if (end == crop + 1) return operations
    // shortcut: a straighten angle the crop moves past is ignored, exact for quarter turns and flips only.
    val orientation = operations.subList(crop + 1, end)
    return operations.subList(0, crop) + orientation +
        (operations[crop] as CropOperation).mapped(orientationMatrix(orientation)) +
        operations.subList(end, operations.size)
}

private val IDENTITY = intArrayOf(1, 0, 0, 1)

/**
 * The quarter turns and flips of [operations] as a 2x2 matrix [a, b, c, d] on coordinates centred in the picture,
 * x' = a x + b y, y' = c x + d y. A quarter turn is clockwise, as in RecipeRenderer: (x, y) -> (-y, x).
 */
private fun orientationMatrix(operations: List<EditOperation>): IntArray =
    operations.fold(IDENTITY) { matrix, operation ->
        when (operation) {
            is RotateOperation -> (0 until Math.floorMod(operation.quarterTurns, 4))
                .fold(matrix) { turned, _ -> multiply(intArrayOf(0, -1, 1, 0), turned) }
            is FlipOperation -> multiply(
                intArrayOf(if (operation.horizontal) -1 else 1, 0, 0, if (operation.vertical) -1 else 1), matrix
            )
            else -> matrix
        }
    }

private fun multiply(a: IntArray, b: IntArray): IntArray = intArrayOf(
    a[0] * b[0] + a[1] * b[2], a[0] * b[1] + a[1] * b[3], a[2] * b[0] + a[3] * b[2], a[2] * b[1] + a[3] * b[3]
)

/** The inverse of a turn and flip matrix. */
private fun transpose(m: IntArray): IntArray = intArrayOf(m[0], m[2], m[1], m[3])

private fun CropOperation.mapped(m: IntArray): CropOperation {
    val x0 = left - .5f; val y0 = top - .5f; val x1 = right - .5f; val y1 = bottom - .5f
    val xa = m[0] * x0 + m[1] * y0 + .5f; val ya = m[2] * x0 + m[3] * y0 + .5f
    val xb = m[0] * x1 + m[1] * y1 + .5f; val yb = m[2] * x1 + m[3] * y1 + .5f
    return CropOperation(
        minOf(xa, xb).coerceIn(0f, 1f), minOf(ya, yb).coerceIn(0f, 1f),
        maxOf(xa, xb).coerceIn(0f, 1f), maxOf(ya, yb).coerceIn(0f, 1f)
    )
}

internal fun EditOperation.isSpatial(): Boolean = this is HealOperation || this is LocalAdjustmentOperation

private fun EditRecipe.otherSteps(): List<EditOperation> =
    operations.filterNot { it.isGeometry() || it.isSpatial() }

/**
 * [after] with its heal and local steps replaced by those of [base], moved from [base]'s frame to [after]'s so they
 * cover the same picture content. Both hold the same other steps in order, and spatial steps follow all geometry.
 */
internal fun keepOnContent(
    base: List<EditOperation>,
    after: List<EditOperation>,
    sourceSize: ImageSize
): List<EditOperation> {
    val from = frameOf(base, sourceSize)
    val to = frameOf(after, sourceSize)
    val change = if (from == to) null else FrameChange(from, to)
    val result = after.filterNot { it.isSpatial() }.toMutableList()
    val geometry = after.count { it.isGeometry() }
    var others = 0
    for (operation in base) {
        if (operation.isGeometry()) continue
        if (operation.isSpatial()) {
            result.add(geometry + others, (if (change == null) operation else change.apply(operation)) ?: continue)
        }
        others++
    }
    return result
}

/** Where geometry puts a source pixel: x' = a x + b y + tx, y' = c x + d y + ty, in a [width] by [height] picture. */
private data class Frame(
    val a: Double, val b: Double, val c: Double, val d: Double,
    val tx: Double, val ty: Double, val width: Double, val height: Double
) {
    fun then(a: Double, b: Double, c: Double, d: Double, tx: Double, ty: Double, width: Double, height: Double) =
        Frame(
            a * this.a + b * this.c, a * this.b + b * this.d, c * this.a + d * this.c, c * this.b + d * this.d,
            a * this.tx + b * this.ty + tx, c * this.tx + d * this.ty + ty, width, height
        )
}

/** The frame the crops, turns and flips among [operations] make, as RecipeRenderer applies them. */
private fun frameOf(operations: List<EditOperation>, source: ImageSize): Frame = operations.fold(
    Frame(1.0, 0.0, 0.0, 1.0, 0.0, 0.0, source.width.toDouble(), source.height.toDouble())
) { frame, operation ->
    when (operation) {
        is CropOperation -> frame.then(
            1.0, 0.0, 0.0, 1.0, -operation.left * frame.width, -operation.top * frame.height,
            (operation.right - operation.left) * frame.width, (operation.bottom - operation.top) * frame.height
        )
        is FlipOperation -> frame.then(
            if (operation.horizontal) -1.0 else 1.0, 0.0, 0.0, if (operation.vertical) -1.0 else 1.0,
            if (operation.horizontal) frame.width else 0.0, if (operation.vertical) frame.height else 0.0,
            frame.width, frame.height
        )
        is RotateOperation -> {
            var turned = (0 until Math.floorMod(operation.quarterTurns, 4)).fold(frame) { previous, _ ->
                previous.then(0.0, -1.0, 1.0, 0.0, previous.height, 0.0, previous.height, previous.width)
            }
            if (abs(operation.angleDegrees % 360f) > 0.000001f) {
                val radians = Math.toRadians(operation.angleDegrees.toDouble())
                val cos = cos(radians)
                val sin = sin(radians)
                val (width, height) = if (operation.cropToFit) inscribed(turned.width, turned.height, radians) else
                    (turned.width * abs(cos) + turned.height * abs(sin)) to (turned.width * abs(sin) + turned.height * abs(cos))
                val cx = turned.width / 2
                val cy = turned.height / 2
                turned = turned.then(
                    cos, -sin, sin, cos, width / 2 - cos * cx + sin * cy, height / 2 - sin * cx - cos * cy, width, height
                )
            }
            turned
        }
        else -> frame
    }
}

/** Moves heal spots and masks from the picture [from] shows to the one [to] shows. */
private class FrameChange(private val from: Frame, private val to: Frame) {
    // to · from⁻¹; turns and mirrors are undone by their transpose.
    private val m00 = to.a * from.a + to.b * from.b
    private val m01 = to.a * from.c + to.b * from.d
    private val m10 = to.c * from.a + to.d * from.b
    private val m11 = to.c * from.c + to.d * from.d
    // Brush sizes are relative to the shorter side, and pixels keep their size.
    private val sizeScale = (min(from.width, from.height) / min(to.width, to.height)).toFloat()

    private fun map(point: MaskPoint): Pair<Double, Double> {
        val x = point.x * from.width - from.tx
        val y = point.y * from.height - from.ty
        return (m00 * x + m01 * y + to.tx) / to.width to (m10 * x + m11 * y + to.ty) / to.height
    }

    private fun clamped(point: MaskPoint) =
        map(point).let { (x, y) -> MaskPoint(x.toFloat().coerceIn(0f, 1f), y.toFloat().coerceIn(0f, 1f)) }

    private fun inside(point: MaskPoint) = map(point).takeIf { (x, y) ->
        x in -EDGE..1 + EDGE && y in -EDGE..1 + EDGE
    }?.let { clamped(point) }

    // Points that leave the picture are dropped; saved recipes only allow points inside it.
    private fun strokes(strokes: List<BrushStroke>, maximumSize: Float) = strokes.mapNotNull { stroke ->
        stroke.points.mapNotNull(::inside).takeIf { it.isNotEmpty() }
            ?.let { stroke.copy(points = it, size = (stroke.size * sizeScale).coerceAtMost(maximumSize)) }
    }

    /** [operation] on the same content, or null when a gradient collapsed outside the picture. */
    fun apply(operation: EditOperation): EditOperation? = when (operation) {
        is HealOperation -> HealOperation(strokes(operation.strokes, MAX_HEAL_SIZE))
        is LocalAdjustmentOperation -> when (val mask = operation.mask) {
            is BrushMask -> BrushMask(strokes(mask.strokes, 1f))
            is LinearGradientMask -> LinearGradientMask(clamped(mask.start), clamped(mask.end), mask.invert)
                .takeIf { it.start != it.end }
            is RadialGradientMask -> radial(mask)
            WholePictureMask -> mask
        }?.let { operation.copy(mask = it) }
        else -> operation
    }

    /** The ellipse as a quadratic form in normalised offsets, carried through the inverse of the point mapping. */
    private fun radial(mask: RadialGradientMask): RadialGradientMask {
        val l00 = m00 * from.width / to.width
        val l01 = m01 * from.height / to.width
        val l10 = m10 * from.width / to.height
        val l11 = m11 * from.height / to.height
        val det = l00 * l11 - l01 * l10
        val k00 = l11 / det
        val k01 = -l01 / det
        val k10 = -l10 / det
        val k11 = l00 / det
        val radians = Math.toRadians(mask.rotationDegrees.toDouble())
        val c = cos(radians)
        val s = sin(radians)
        val ix = 1.0 / (mask.radiusX * mask.radiusX)
        val iy = 1.0 / (mask.radiusY * mask.radiusY)
        val q00 = c * c * ix + s * s * iy
        val q01 = c * s * (ix - iy)
        val q11 = s * s * ix + c * c * iy
        val p = k00 * (q00 * k00 + q01 * k10) + k10 * (q01 * k00 + q11 * k10)
        val q = k00 * (q00 * k01 + q01 * k11) + k10 * (q01 * k01 + q11 * k11)
        val r = k01 * (q00 * k01 + q01 * k11) + k11 * (q01 * k01 + q11 * k11)
        val mean = (p + r) / 2
        val spread = hypot((p - r) / 2, q)
        // The direction of the larger value, which is the shorter radius.
        var angle = atan2(2 * q, p - r) / 2
        var radiusX = 1 / sqrt(mean + spread)
        var radiusY = 1 / sqrt(mean - spread)
        // Keep which radius is the longer one, so the handles do not swap.
        if (mask.radiusX > mask.radiusY) {
            angle += PI / 2
            radiusX = radiusY.also { radiusY = radiusX }
        }
        return mask.copy(
            center = clamped(mask.center),
            radiusX = radiusX.toFloat().coerceIn(MINIMUM_RADIUS, 1f),
            radiusY = radiusY.toFloat().coerceIn(MINIMUM_RADIUS, 1f),
            rotationDegrees = Math.toDegrees(angle).toFloat()
        )
    }
}

private const val EDGE = 1e-4
private const val MINIMUM_RADIUS = .001f

enum class CropAspect(val width: Int, val height: Int) {
    FREE(0, 0), ORIGINAL(0, 0), SQUARE(1, 1), FOUR_THREE(4, 3), SIXTEEN_NINE(16, 9), THREE_TWO(3, 2)
}

data class NormalizedCrop(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** Largest centred crop of [aspect] inside the image. */
fun cropForAspect(imageWidth: Int, imageHeight: Int, aspect: CropAspect): NormalizedCrop {
    require(imageWidth > 0 && imageHeight > 0)
    if (aspect == CropAspect.FREE || aspect == CropAspect.ORIGINAL) return NormalizedCrop(0f, 0f, 1f, 1f)
    val target = aspect.width.toFloat() / aspect.height
    val source = imageWidth.toFloat() / imageHeight
    return if (source > target) {
        val width = target / source
        NormalizedCrop((1f - width) / 2f, 0f, (1f + width) / 2f, 1f)
    } else {
        val height = source / target
        NormalizedCrop(0f, (1f - height) / 2f, 1f, (1f + height) / 2f)
    }
}

/** The smallest side a crop may keep, so that a dragged corner never collapses the frame. */
const val MINIMUM_CROP_SIDE = .05f

/**
 * Where [position] lies inside the displayed picture, which starts at [start] and is [size] long.
 * The crop frame follows the picture, not the whole view, so the black letterbox maps to 0 or 1.
 */
fun cropFractionForPosition(position: Float, start: Float, size: Float): Float =
    if (size <= 0f) 0f else ((position - start) / size).coerceIn(0f, 1f)

/** [crop] with [corner] (0 top left, clockwise) moved to ([x], [y]), keeping [MINIMUM_CROP_SIDE]. */
fun moveCropCorner(crop: NormalizedCrop, corner: Int, x: Float, y: Float): NormalizedCrop {
    val left = x.coerceAtMost(crop.right - MINIMUM_CROP_SIDE)
    val right = x.coerceAtLeast(crop.left + MINIMUM_CROP_SIDE)
    val top = y.coerceAtMost(crop.bottom - MINIMUM_CROP_SIDE)
    val bottom = y.coerceAtLeast(crop.top + MINIMUM_CROP_SIDE)
    return when (corner) {
        0 -> crop.copy(left = left, top = top)
        1 -> crop.copy(right = right, top = top)
        2 -> crop.copy(right = right, bottom = bottom)
        else -> crop.copy(left = left, bottom = bottom)
    }
}

fun rulerValueForPosition(position: Float, width: Float, minimum: Float, maximum: Float, step: Float): Float {
    require(width > 0f && maximum > minimum && step > 0f)
    val raw = minimum + position.coerceIn(0f, width) / width * (maximum - minimum)
    return ((raw / step).roundToInt() * step).coerceIn(minimum, maximum)
}

fun rulerPositionForValue(value: Float, width: Float, minimum: Float, maximum: Float): Float {
    require(width > 0f && maximum > minimum)
    return (value.coerceIn(minimum, maximum) - minimum) / (maximum - minimum) * width
}

const val RULER_HOLD_MILLIS = 250L

fun rulerMayStart(downTimeMillis: Long, eventTimeMillis: Long, movedBeyondSlop: Boolean): Boolean =
    !movedBeyondSlop && eventTimeMillis - downTimeMillis >= RULER_HOLD_MILLIS
