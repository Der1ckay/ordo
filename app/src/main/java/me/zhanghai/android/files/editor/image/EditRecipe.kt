/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * Version 2 adds layers (opacity, hiding, a layer over the whole picture) to the local adjustments of version 1. A
 * version-1 file is read as the same recipe: its local adjustments are layers at full opacity. A recipe is written with
 * the lowest version that holds it, so an edit without the new layer settings stays a version-1 file, readable by
 * earlier app versions; those refuse a version-2 file instead of silently dropping its layers.
 */
data class EditRecipe(val operations: List<EditOperation>, val version: Int = CURRENT_VERSION) {
    init { require(version == CURRENT_VERSION) }

    /** The version this recipe is written as. */
    val fileVersion get() = if (operations.any { it is LocalAdjustmentOperation && it.needsVersion2 }) 2 else 1

    fun toJson(): String {
        return operations.joinToString(prefix = "{\"version\":$fileVersion,\"operations\":[", postfix = "]}") {
            canonicalJson(it.toJsonObject())
        }
    }

    companion object {
        const val CURRENT_VERSION = 2

        fun parse(json: String): LoadedRecipe {
            val root = JSONObject(json)
            val version = root.getInt("version")
            require(version in 1..CURRENT_VERSION) { "Unsupported edit recipe version: $version" }
            val operations = root.getJSONArray("operations")
            val parsed = ArrayList<EditOperation>(operations.length())
            val unknown = ArrayList<String>()
            for (index in 0 until operations.length()) {
                val objectValue = operations.getJSONObject(index)
                val operation = parseOperation(objectValue)
                parsed += operation
                if (operation is UnknownOperation) unknown += operation.operationType
            }
            requireSafeLimits(parsed)
            // Version 1 holds nothing of version 2, so it migrates unchanged; a version-1 file using it is crafted.
            require(version == 2 || parsed.none { it is LocalAdjustmentOperation && it.needsVersion2 }) {
                "Layer settings need recipe version 2"
            }
            return LoadedRecipe(EditRecipe(parsed), unknown)
        }
    }
}

data class LoadedRecipe(val recipe: EditRecipe, val unknownOperationTypes: List<String>)

private fun EditOperation.toJsonObject(): JSONObject = when (this) {
    is CropOperation -> objectOf("type" to type, "left" to left, "top" to top, "right" to right, "bottom" to bottom)
    is RotateOperation -> objectOf("type" to type, "quarter_turns" to quarterTurns, "angle_degrees" to angleDegrees, "crop_to_fit" to cropToFit)
    is FlipOperation -> objectOf("type" to type, "horizontal" to horizontal, "vertical" to vertical)
    is ExposureOperation -> objectOf("type" to type, "ev" to ev)
    is ContrastOperation -> objectOf("type" to type, "factor" to factor)
    is WhiteBalanceOperation -> objectOf("type" to type, "temperature" to temperature, "tint" to tint)
    is LevelsOperation -> objectOf("type" to type, "black" to JSONArray(black), "white" to JSONArray(white), "gamma" to JSONArray(gamma))
    is CurvesOperation -> objectOf("type" to type, "master" to master.toJson(), "red" to red.toJson(), "green" to green.toJson(), "blue" to blue.toJson())
    is HslOperation -> objectOf("type" to type, "ranges" to JSONArray().also { array -> ranges.forEach { array.put(objectOf("hue" to it.hueDegrees, "saturation" to it.saturation, "lightness" to it.lightness)) } })
    is VibranceSaturationOperation -> objectOf("type" to type, "vibrance" to vibrance, "saturation" to saturation)
    is LutOperation -> objectOf("type" to type, "lut_id" to lutId, "strength" to strength)
    is HealOperation -> objectOf(
        "type" to type,
        "strokes" to JSONArray().also { array -> strokes.forEach { array.put(it.toJsonObject()) } }
    )
    is ToneOperation -> objectOf("type" to type, "blacks" to blacks, "highlights" to highlights, "shadows" to shadows, "whites" to whites)
    is VignetteOperation -> objectOf("type" to type, "amount" to amount, "feather" to feather, "midpoint" to midpoint)
    is GrainOperation -> objectOf("type" to type, "amount" to amount, "size" to size)
    // Radius and masking only when changed, so a recipe from before they existed is written back unchanged.
    is SharpenOperation -> objectOf("type" to type, "amount" to amount).apply {
        if (masking != 0f) put("masking", masking)
        if (radius != 1f) put("radius", radius)
    }
    is NoiseReductionOperation -> objectOf("type" to type, "color" to color, "luminance" to luminance)
    is LocalContrastOperation -> objectOf("type" to type, "clarity" to clarity, "dehaze" to dehaze, "texture" to texture)
    is ColorGradingOperation -> objectOf(
        "type" to type, "balance" to balance, "blend" to blend,
        "highlights_amount" to highlightsAmount, "highlights_hue" to highlightsHue,
        "midtones_amount" to midtonesAmount, "midtones_hue" to midtonesHue,
        "shadows_amount" to shadowsAmount, "shadows_hue" to shadowsHue
    )
    // Opacity and visibility only when changed, so a plain local adjustment stays as version 1 wrote it.
    is LocalAdjustmentOperation -> objectOf(
        "type" to type,
        "adjustments" to JSONArray().also { array -> adjustments.forEach { array.put(it.toJsonObject()) } },
        "mask" to mask.toJsonObject()
    ).apply {
        if (opacity != 1f) put("opacity", opacity)
        if (!visible) put("visible", false)
    }
    is UnknownOperation -> JSONObject(canonicalJson)
}

private fun BrushStroke.toJsonObject() = objectOf(
    "erase" to erase,
    "points" to JSONArray().also { array -> points.forEach { array.put(it.toJson()) } },
    "size" to size,
    "softness" to softness
)

private fun Mask.toJsonObject(): JSONObject = when (this) {
    is LinearGradientMask -> if (invert) {
        objectOf(
            "type" to "linear_gradient", "end" to end.toJson(), "invert" to true,
            "start" to start.toJson()
        )
    } else {
        objectOf("type" to "linear_gradient", "end" to end.toJson(), "start" to start.toJson())
    }
    is RadialGradientMask -> objectOf(
        "type" to "radial_gradient", "center" to center.toJson(), "feather" to feather,
        "invert" to invert, "radius_x" to radiusX, "radius_y" to radiusY,
        "rotation_degrees" to rotationDegrees
    )
    WholePictureMask -> objectOf("type" to "whole_picture")
    is BrushMask -> objectOf(
        "type" to "brush",
        "strokes" to JSONArray().also { array -> strokes.forEach { stroke ->
            array.put(objectOf(
                "erase" to stroke.erase,
                "points" to JSONArray().also { points -> stroke.points.forEach { points.put(it.toJson()) } },
                "size" to stroke.size,
                "softness" to stroke.softness
            ))
        } }
    )
}

private fun MaskPoint.toJson() = JSONArray().put(x).put(y)

private fun parseOperation(value: JSONObject): EditOperation = when (val type = value.getString("type")) {
    "crop" -> CropOperation(value.float("left"), value.float("top"), value.float("right"), value.float("bottom"))
    "rotate" -> RotateOperation(value.optInt("quarter_turns"), value.optDouble("angle_degrees", 0.0).toFloat(), value.optBoolean("crop_to_fit", true))
    "flip" -> FlipOperation(value.optBoolean("horizontal"), value.optBoolean("vertical"))
    "exposure" -> ExposureOperation(value.float("ev"))
    "contrast" -> ContrastOperation(value.float("factor"))
    "white_balance" -> WhiteBalanceOperation(value.float("temperature"), value.float("tint"))
    "levels" -> LevelsOperation(value.getJSONArray("black").floats(), value.getJSONArray("white").floats(), value.getJSONArray("gamma").floats())
    "curves" -> CurvesOperation(value.getJSONArray("master").points(), value.getJSONArray("red").points(), value.getJSONArray("green").points(), value.getJSONArray("blue").points())
    "hsl" -> HslOperation(value.getJSONArray("ranges").let { array -> List(array.length()) { index -> array.getJSONObject(index).let { HslAdjustment(it.float("hue"), it.float("saturation"), it.float("lightness")) } } })
    "vibrance_saturation" -> VibranceSaturationOperation(value.float("vibrance"), value.float("saturation"))
    "lut" -> LutOperation(value.getString("lut_id"), value.float("strength"))
    "heal" -> HealOperation(parseBrushStrokes(value.getJSONArray("strokes")))
    "tone" -> ToneOperation(value.float("highlights"), value.float("shadows"), value.float("whites"), value.float("blacks"))
    "vignette" -> VignetteOperation(value.float("amount"), value.float("midpoint"), value.float("feather"))
    "grain" -> GrainOperation(value.float("amount"), value.float("size"))
    "sharpen" -> SharpenOperation(
        value.float("amount"), value.optDouble("radius", 1.0).toFloat(), value.optDouble("masking", 0.0).toFloat()
    )
    "noise_reduction" -> NoiseReductionOperation(value.float("luminance"), value.float("color"))
    "local_contrast" -> LocalContrastOperation(value.float("clarity"), value.float("texture"), value.float("dehaze"))
    "color_grading" -> ColorGradingOperation(
        value.float("shadows_hue"), value.float("shadows_amount"), value.float("midtones_hue"),
        value.float("midtones_amount"), value.float("highlights_hue"), value.float("highlights_amount"),
        value.float("balance"), value.float("blend")
    )
    "local_adjustment" -> LocalAdjustmentOperation(
        parseMask(value.getJSONObject("mask")),
        value.getJSONArray("adjustments").let { array ->
            List(array.length()) { index -> parseOperation(array.getJSONObject(index)) }
        },
        value.optDouble("opacity", 1.0).toFloat(),
        value.optBoolean("visible", true)
    )
    else -> UnknownOperation(type, canonicalJson(value))
}

private fun parseMask(value: JSONObject): Mask = when (val type = value.getString("type")) {
    "linear_gradient" -> LinearGradientMask(
        value.getJSONArray("start").maskPoint(), value.getJSONArray("end").maskPoint(),
        value.optBoolean("invert")
    )
    "radial_gradient" -> RadialGradientMask(
        value.getJSONArray("center").maskPoint(), value.float("radius_x"), value.float("radius_y"),
        value.optDouble("rotation_degrees", 0.0).toFloat(), value.float("feather"),
        value.optBoolean("invert")
    )
    "brush" -> BrushMask(parseBrushStrokes(value.getJSONArray("strokes")))
    "whole_picture" -> WholePictureMask
    else -> throw IllegalArgumentException("Unknown local adjustment mask: $type")
}

private fun parseBrushStrokes(strokes: JSONArray) = List(strokes.length()) { index ->
    strokes.getJSONObject(index).let { stroke ->
        BrushStroke(
            stroke.getJSONArray("points").let { points ->
                List(points.length()) { points.getJSONArray(it).maskPoint() }
            },
            stroke.float("size"), stroke.float("softness"), stroke.optBoolean("erase")
        )
    }
}

private fun objectOf(vararg entries: Pair<String, Any?>) = JSONObject().also { objectValue -> entries.forEach { objectValue.put(it.first, it.second) } }
private fun JSONObject.float(name: String) = getDouble(name).toFloat()
private fun JSONArray.floats() = List(length()) { getDouble(it).toFloat() }
private fun List<CurvePoint>.toJson() = JSONArray().also { array -> forEach { array.put(JSONArray().put(it.x).put(it.y)) } }
private fun JSONArray.points() = List(length()) { index -> getJSONArray(index).let { CurvePoint(it.getDouble(0).toFloat(), it.getDouble(1).toFloat()) } }
private fun JSONArray.maskPoint(): MaskPoint {
    require(length() == 2) { "Mask point must contain x and y" }
    return MaskPoint(getDouble(0).toFloat(), getDouble(1).toFloat())
}

/** Canonicalizes unknown objects so their fields survive with deterministic ordering. */
private fun canonicalJson(value: Any?): String = when (value) {
    null, JSONObject.NULL -> "null"
    is JSONObject -> {
        val names = mutableListOf<String>()
        val keys = value.keys()
        while (keys.hasNext()) names += keys.next()
        names.sortWith(compareBy<String> { if (it == "type") 0 else 1 }.thenBy { it })
        names.joinToString(prefix = "{", postfix = "}") { JSONObject.quote(it) + ":" + canonicalJson(value.get(it)) }
    }
    is JSONArray -> (0 until value.length()).joinToString(prefix = "[", postfix = "]") { canonicalJson(value.get(it)) }
    is String -> JSONObject.quote(value)
    is Boolean, is Number -> value.toString()
    else -> JSONObject.quote(value.toString())
}

/**
 * A recipe file sits beside the picture and may come from anywhere: bound the work it can ask for, so a crafted file
 * cannot freeze or exhaust the app. Real edits stay far below these limits (the editor merges repeated adjustments).
 */
internal fun requireSafeLimits(operations: List<EditOperation>) {
    require(operations.size <= MAX_OPERATIONS) { "Edit recipe has too many operations: ${operations.size}" }
    val rotations = operations.filterIsInstance<RotateOperation>()
    rotations.forEach {
        require(it.angleDegrees.isFinite() && abs(it.angleDegrees) <= 360f) { "Rotation angle out of range" }
        require(it.quarterTurns in -8..8) { "Quarter turns out of range" }
    }
    require(rotations.count { abs(it.angleDegrees % 360f) > 0.000001f } <= MAX_FREE_ROTATIONS) { "Too many free rotations" }
    operations.filterIsInstance<CurvesOperation>().forEach { curves ->
        require(listOf(curves.master, curves.red, curves.green, curves.blue).all { it.size <= MAX_CURVE_POINTS }) {
            "Curve has too many points"
        }
    }
    require(operations.count { it is LutOperation } <= 1) { "Edit recipe has more than one LUT" }
    val heals = operations.filterIsInstance<HealOperation>()
    require(heals.size <= 1) { "Edit recipe has more than one heal operation" }
    heals.forEach { heal ->
        require(heal.strokes.isNotEmpty()) { "Heal operation must contain a stroke" }
        require(heal.strokes.size <= MAX_HEAL_STROKES) { "Heal operation has too many strokes" }
        heal.strokes.forEach { stroke ->
            requireSafeBrushStroke(stroke, MAX_HEAL_SIZE)
            require(!stroke.erase) { "Heal strokes cannot erase" }
        }
    }
    val healIndex = operations.indexOfFirst { it is HealOperation }
    if (healIndex >= 0) {
        require(operations.take(healIndex).all { it is CropOperation || it is RotateOperation || it is FlipOperation }) {
            "Heal must follow picture geometry and precede colour operations"
        }
        require(operations.drop(healIndex + 1).none { it is CropOperation || it is RotateOperation || it is FlipOperation }) {
            "Heal must follow picture geometry"
    }
}

    // Sharpening reads up to 49 upstream pixels per output pixel; chained copies would multiply that work.
    require(operations.count { it is SharpenOperation } <= 1) { "Edit recipe has more than one sharpen step" }
    require(operations.count { it is NoiseReductionOperation } <= 1) { "Edit recipe has more than one noise reduction" }
    // Each reads the whole picture beneath it once more for its blurred maps.
    require(operations.count { it is LocalContrastOperation } <= 1) { "Edit recipe has more than one local contrast step" }
    fun unit(value: Float, name: String) = require(value.isFinite() && value in -1f..1f) { "$name out of range" }
    operations.forEach { operation ->
        when (operation) {
            is ToneOperation -> listOf(operation.highlights, operation.shadows, operation.whites, operation.blacks).forEach { unit(it, "Tone") }
            is VignetteOperation -> {
                unit(operation.amount, "Vignette")
                require(operation.midpoint.isFinite() && operation.midpoint in 0f..1f && operation.feather.isFinite() && operation.feather in 0f..1f) { "Vignette shape out of range" }
            }
            is GrainOperation -> require(operation.amount.isFinite() && operation.amount in 0f..1f && operation.size.isFinite() && operation.size in 1f..4f) { "Grain out of range" }
            is SharpenOperation -> require(
                operation.amount.isFinite() && operation.amount in 0f..1f &&
                    operation.masking.isFinite() && operation.masking in 0f..1f
            ) { "Sharpen out of range" }
            is NoiseReductionOperation -> require(
                operation.luminance.isFinite() && operation.luminance in 0f..1f &&
                    operation.color.isFinite() && operation.color in 0f..1f
            ) { "Noise reduction out of range" }
            is LocalContrastOperation -> listOf(operation.clarity, operation.texture, operation.dehaze).forEach { unit(it, "Local contrast") }
            is ColorGradingOperation -> with(operation) {
                listOf(shadowsHue, midtonesHue, highlightsHue).forEach {
                    require(it.isFinite() && it in 0f..360f) { "Grading hue out of range" }
                }
                listOf(shadowsAmount, midtonesAmount, highlightsAmount, blend).forEach {
                    require(it.isFinite() && it in 0f..1f) { "Grading amount out of range" }
                }
                unit(balance, "Grading balance")
            }
            else -> Unit
        }
    }
    val localAdjustments = operations.filterIsInstance<LocalAdjustmentOperation>()
    require(localAdjustments.size <= MAX_LOCAL_ADJUSTMENTS) { "Edit recipe has too many local adjustments" }
    val firstLocal = operations.indexOfFirst { it is LocalAdjustmentOperation }
    require(firstLocal < 0 || operations.drop(firstLocal + 1).none {
        it is CropOperation || it is RotateOperation || it is FlipOperation
    }) { "Local adjustments must follow picture geometry" }
    localAdjustments.forEach { local ->
        require(local.adjustments.isNotEmpty()) { "Local adjustment must contain an adjustment" }
        require(local.adjustments.all(EditOperation::isLocalAdjustmentValue)) {
            "Unsupported operation inside local adjustment"
        }
        local.adjustments.forEach(::requireSafeLocalAdjustment)
        // One value of each kind per area; the editor merges repeated changes, so more is a crafted file.
        require(local.adjustments.size <= MAX_ADJUSTMENTS_PER_LOCAL &&
            local.adjustments.map { it::class }.distinct().size == local.adjustments.size) {
            "Local adjustment repeats or holds too many values"
        }
        requireSafeMask(local.mask)
        require(local.opacity.isFinite() && local.opacity in 0f..1f) { "Layer opacity out of range" }
    }
    // Nested values count against the whole recipe's budget, and brush points across all masks are bounded together:
    // the renderer may test every point for a pixel, so the total, not the per-stroke count, sets the worst case.
    require(operations.size + localAdjustments.sumOf { it.adjustments.size } <= MAX_OPERATIONS) {
        "Edit recipe has too many operations"
    }
    val brushPoints = localAdjustments.sumOf { local ->
        (local.mask as? BrushMask)?.strokes?.sumOf { it.points.size } ?: 0
    } + heals.sumOf { heal -> heal.strokes.sumOf { it.points.size } }
    require(brushPoints <= MAX_BRUSH_POINTS_TOTAL) { "Brush masks have too many points" }
}

private fun requireSafeLocalAdjustment(operation: EditOperation) {
    when (operation) {
        is ExposureOperation -> require(operation.ev.isFinite() && operation.ev in -2f..2f)
        is ContrastOperation -> require(operation.factor.isFinite() && operation.factor in .5f..1.5f)
        is WhiteBalanceOperation -> require(
            operation.temperature.isFinite() && operation.temperature in -1f..1f &&
                operation.tint.isFinite() && operation.tint in -1f..1f
        )
        is VibranceSaturationOperation -> require(
            operation.vibrance.isFinite() && operation.vibrance in -1f..1f &&
                operation.saturation.isFinite() && operation.saturation in -1f..1f
        )
        else -> throw IllegalArgumentException("Unsupported local adjustment")
    }
}

private fun requireSafeMask(mask: Mask) {
    fun point(point: MaskPoint) = require(
        point.x.isFinite() && point.y.isFinite() && point.x in 0f..1f && point.y in 0f..1f
    ) { "Mask point out of range" }
    when (mask) {
        is LinearGradientMask -> {
            point(mask.start); point(mask.end)
            require(mask.start != mask.end) { "Linear gradient points must differ" }
        }
        is RadialGradientMask -> {
            point(mask.center)
            require(mask.radiusX.isFinite() && mask.radiusX > 0f && mask.radiusX <= 1f)
            require(mask.radiusY.isFinite() && mask.radiusY > 0f && mask.radiusY <= 1f)
            require(mask.rotationDegrees.isFinite() && abs(mask.rotationDegrees) <= 360f)
            require(mask.feather.isFinite() && mask.feather in 0f..1f)
        }
        is BrushMask -> {
            require(mask.strokes.size <= MAX_BRUSH_STROKES) { "Brush mask has too many strokes" }
            mask.strokes.forEach { requireSafeBrushStroke(it, 1f) }
        }
        WholePictureMask -> Unit
    }
}

private fun requireSafeBrushStroke(stroke: BrushStroke, maximumSize: Float) {
    require(stroke.points.isNotEmpty() && stroke.points.size <= MAX_BRUSH_POINTS) {
        "Brush stroke has an invalid number of points"
    }
    stroke.points.forEach { point ->
        require(point.x.isFinite() && point.y.isFinite() && point.x in 0f..1f && point.y in 0f..1f) {
            "Mask point out of range"
        }
    }
    require(stroke.size.isFinite() && stroke.size > 0f && stroke.size <= maximumSize)
    require(stroke.softness.isFinite() && stroke.softness in 0f..1f)
}

internal const val MAX_OPERATIONS = 64
internal const val MAX_FREE_ROTATIONS = 2
internal const val MAX_CURVE_POINTS = 32
internal const val MAX_LOCAL_ADJUSTMENTS = 8
internal const val MAX_BRUSH_STROKES = 200
internal const val MAX_BRUSH_POINTS = 2000
internal const val MAX_BRUSH_POINTS_TOTAL = 20_000
internal const val MAX_HEAL_STROKES = 64
internal const val MAX_HEAL_SIZE = .15f
internal const val MAX_ADJUSTMENTS_PER_LOCAL = 4
