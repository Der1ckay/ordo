/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

sealed interface EditOperation {
    val type: String
    fun apply(input: PixelBuffer): PixelBuffer
}

data class CropOperation(val left: Float, val top: Float, val right: Float, val bottom: Float) : EditOperation {
    override val type = "crop"
    init { require(left in 0f..1f && top in 0f..1f && right in 0f..1f && bottom in 0f..1f && right > left && bottom > top) }
    override fun apply(input: PixelBuffer): PixelBuffer {
        val x0 = (left * input.width).roundToInt().coerceIn(0, input.width - 1)
        val y0 = (top * input.height).roundToInt().coerceIn(0, input.height - 1)
        val x1 = (right * input.width).roundToInt().coerceIn(x0 + 1, input.width)
        val y1 = (bottom * input.height).roundToInt().coerceIn(y0 + 1, input.height)
        val output = FloatArray((x1 - x0) * (y1 - y0) * 4)
        for (y in y0 until y1) input.pixels.copyInto(output, (y - y0) * (x1 - x0) * 4, (y * input.width + x0) * 4, (y * input.width + x1) * 4)
        return PixelBuffer(x1 - x0, y1 - y0, output)
    }
}

data class RotateOperation(val quarterTurns: Int = 0, val angleDegrees: Float = 0f, val cropToFit: Boolean = true) : EditOperation {
    override val type = "rotate"
    override fun apply(input: PixelBuffer): PixelBuffer {
        var result = input
        repeat(((quarterTurns % 4) + 4) % 4) {
            val output = FloatArray(result.width * result.height * 4)
            val newWidth = result.height
            for (y in 0 until result.height) for (x in 0 until result.width) {
                val destination = (x * newWidth + (result.height - 1 - y)) * 4
                result.pixels.copyInto(output, destination, (y * result.width + x) * 4, (y * result.width + x) * 4 + 4)
            }
            result = PixelBuffer(result.height, result.width, output)
        }
        if (abs(angleDegrees % 360f) < 0.000001f) return result
        return rotateFree(result, angleDegrees, cropToFit)
    }
}

private fun rotateFree(input: PixelBuffer, degrees: Float, cropToFit: Boolean): PixelBuffer {
    val radians = Math.toRadians(degrees.toDouble())
    val sine = abs(sin(radians))
    val cosine = abs(cos(radians))
    val (width, height) = if (cropToFit) largestInscribed(input.width.toDouble(), input.height.toDouble(), radians)
    else (input.width * cosine + input.height * sine) to (input.width * sine + input.height * cosine)
    require(width * height <= MAX_RENDER_PIXELS) { "Rotated picture too large" }
    val outputWidth = max(1, floor(width).toInt())
    val outputHeight = max(1, floor(height).toInt())
    val output = FloatArray(outputWidth * outputHeight * 4)
    val cos = cos(-radians)
    val sin = sin(-radians)
    for (y in 0 until outputHeight) for (x in 0 until outputWidth) {
        val dx = x + 0.5 - outputWidth / 2.0
        val dy = y + 0.5 - outputHeight / 2.0
        val sourceX = dx * cos - dy * sin + input.width / 2.0 - 0.5
        val sourceY = dx * sin + dy * cos + input.height / 2.0 - 0.5
        bilinear(input, sourceX, sourceY, output, (y * outputWidth + x) * 4)
    }
    return PixelBuffer(outputWidth, outputHeight, output)
}

private fun largestInscribed(width: Double, height: Double, angle: Double): Pair<Double, Double> {
    val sin = abs(sin(angle)); val cos = abs(cos(angle))
    if (sin < 1e-12 || cos < 1e-12) return width to height
    val long = max(width, height); val short = min(width, height)
    if (abs(cos * cos - sin * sin) < 1e-12 && abs(width - height) < 1e-12) return (short / sqrt(2.0)) to (short / sqrt(2.0))
    return if (short <= 2 * sin * cos * long) {
        val side = 0.5 * short
        (side / sin) to (side / cos)
    } else {
        val cos2 = cos * cos - sin * sin
        ((width * cos - height * sin) / cos2) to ((height * cos - width * sin) / cos2)
    }.let { abs(it.first) to abs(it.second) }
}

private fun bilinear(input: PixelBuffer, x: Double, y: Double, output: FloatArray, offset: Int) {
    val x0 = floor(x).toInt(); val y0 = floor(y).toInt(); val fx = (x - x0).toFloat(); val fy = (y - y0).toFloat()
    for (channel in 0..3) {
        fun sample(sx: Int, sy: Int): Float = if (sx in 0 until input.width && sy in 0 until input.height) input.pixels[(sy * input.width + sx) * 4 + channel] else 0f
        output[offset + channel] = sample(x0, y0) * (1 - fx) * (1 - fy) + sample(x0 + 1, y0) * fx * (1 - fy) + sample(x0, y0 + 1) * (1 - fx) * fy + sample(x0 + 1, y0 + 1) * fx * fy
    }
}

data class FlipOperation(val horizontal: Boolean = false, val vertical: Boolean = false) : EditOperation {
    override val type = "flip"
    override fun apply(input: PixelBuffer): PixelBuffer {
        val output = FloatArray(input.pixels.size)
        for (y in 0 until input.height) for (x in 0 until input.width) input.copyPixel(if (horizontal) input.width - 1 - x else x, if (vertical) input.height - 1 - y else y, output, (y * input.width + x) * 4)
        return PixelBuffer(input.width, input.height, output)
    }
}

data class ExposureOperation(val ev: Float) : EditOperation {
    override val type = "exposure"
    override fun apply(input: PixelBuffer) = if (ev == 0f) input.copy(pixels = input.pixels.copyOf()) else input.mapRgb { r, g, b -> floatArrayOf(r * 2f.pow(ev), g * 2f.pow(ev), b * 2f.pow(ev)) }
}

data class ContrastOperation(val factor: Float) : EditOperation {
    override val type = "contrast"
    override fun apply(input: PixelBuffer) = if (factor == 1f) input.copy(pixels = input.pixels.copyOf()) else input.mapRgb { r, g, b -> floatArrayOf(contrast(r), contrast(g), contrast(b)) }
    private fun contrast(value: Float) = (value - 0.18f) * factor + 0.18f
}

data class WhiteBalanceOperation(val temperature: Float = 0f, val tint: Float = 0f) : EditOperation {
    override val type = "white_balance"
    override fun apply(input: PixelBuffer): PixelBuffer {
        if (temperature == 0f && tint == 0f) return input.copy(pixels = input.pixels.copyOf())
        val red = 2f.pow(temperature); val blue = 2f.pow(-temperature); val green = 2f.pow(-tint * 0.5f)
        return input.mapRgb { r, g, b -> floatArrayOf(r * red, g * green, b * blue) }
    }
}

data class LevelsOperation(val black: List<Float> = listOf(0f, 0f, 0f), val white: List<Float> = listOf(1f, 1f, 1f), val gamma: List<Float> = listOf(1f, 1f, 1f)) : EditOperation {
    override val type = "levels"
    init { require(black.size == 3 && white.size == 3 && gamma.size == 3 && (0..2).all { white[it] > black[it] && gamma[it] > 0f }) }
    override fun apply(input: PixelBuffer) = if (black.all { it == 0f } && white.all { it == 1f } && gamma.all { it == 1f }) input.copy(pixels = input.pixels.copyOf()) else input.mapRgb { r, g, b -> floatArrayOf(level(r, 0), level(g, 1), level(b, 2)) }
    private fun level(value: Float, channel: Int) = ((value - black[channel]) / (white[channel] - black[channel])).coerceIn(0f, 1f).pow(1f / gamma[channel])
}

data class CurvePoint(val x: Float, val y: Float)
data class CurvesOperation(val master: List<CurvePoint> = IDENTITY_CURVE, val red: List<CurvePoint> = IDENTITY_CURVE, val green: List<CurvePoint> = IDENTITY_CURVE, val blue: List<CurvePoint> = IDENTITY_CURVE) : EditOperation {
    override val type = "curves"
    init { listOf(master, red, green, blue).forEach(::validateCurve) }
    override fun apply(input: PixelBuffer) = if (listOf(master, red, green, blue).all { it == IDENTITY_CURVE }) input.copy(pixels = input.pixels.copyOf()) else input.mapRgb { r, g, b -> floatArrayOf(curve(curve(r, master), red), curve(curve(g, master), green), curve(curve(b, master), blue)) }
}

val IDENTITY_CURVE = listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f))
private fun validateCurve(points: List<CurvePoint>) { require(points.size >= 2 && points.zipWithNext().all { it.first.x < it.second.x && it.first.y <= it.second.y }) }

/** Fritsch-Carlson monotone cubic Hermite interpolation. */
internal fun curveReference(value: Float, points: List<CurvePoint>): Float = CurveEvaluator(points).evaluate(value)

private class CurveEvaluator(private val points: List<CurvePoint>) {
    private val h = FloatArray(points.size - 1) { points[it + 1].x - points[it].x }
    private val slope = FloatArray(points.size)

    init {
        val delta = FloatArray(h.size) { (points[it + 1].y - points[it].y) / h[it] }
        slope[0] = delta[0]
        slope[slope.lastIndex] = delta.last()
        for (index in 1 until slope.lastIndex) {
            if (delta[index - 1] * delta[index] <= 0f) {
                slope[index] = 0f
            } else {
                val firstWeight = 2f * h[index] + h[index - 1]
                val secondWeight = h[index] + 2f * h[index - 1]
                slope[index] = (firstWeight + secondWeight) /
                    (firstWeight / delta[index - 1] + secondWeight / delta[index])
            }
        }
    }

    fun evaluate(value: Float): Float {
        if (value <= points.first().x) return points.first().y
        if (value >= points.last().x) return points.last().y
        val i = points.zipWithNext().indexOfFirst { value <= it.second.x }
        val t = (value - points[i].x) / h[i]
        return (2*t*t*t-3*t*t+1)*points[i].y + (t*t*t-2*t*t+t)*h[i]*slope[i] +
            (-2*t*t*t+3*t*t)*points[i+1].y + (t*t*t-t*t)*h[i]*slope[i+1]
    }
}

private fun curve(value: Float, points: List<CurvePoint>): Float = curveReference(value, points)

data class HslAdjustment(val hueDegrees: Float = 0f, val saturation: Float = 0f, val lightness: Float = 0f)
data class HslOperation(val ranges: List<HslAdjustment> = List(8) { HslAdjustment() }) : EditOperation {
    override val type = "hsl"
    init { require(ranges.size == 8) }
    override fun apply(input: PixelBuffer): PixelBuffer {
        if (ranges.all { it == HslAdjustment() }) return input.copy(pixels = input.pixels.copyOf())
        return input.mapRgb { r, g, b ->
        val hsl = rgbToHsl(linearToSrgb(r), linearToSrgb(g), linearToSrgb(b))
        var hueShift = 0f; var saturation = 0f; var lightness = 0f
        ranges.forEachIndexed { index, adjustment ->
            val distance = abs(((hsl[0] - index * 45f + 540f) % 360f) - 180f)
            val weight = (1f - distance / 45f).coerceAtLeast(0f)
            hueShift += adjustment.hueDegrees * weight; saturation += adjustment.saturation * weight; lightness += adjustment.lightness * weight
        }
        val rgb = hslToRgb((hsl[0] + hueShift + 360f) % 360f, (hsl[1] + saturation).coerceIn(0f, 1f), (hsl[2] + lightness).coerceIn(0f, 1f))
        floatArrayOf(srgbToLinear(rgb[0]), srgbToLinear(rgb[1]), srgbToLinear(rgb[2]))
        }
    }
}

data class VibranceSaturationOperation(val vibrance: Float = 0f, val saturation: Float = 0f) : EditOperation {
    override val type = "vibrance_saturation"
    override fun apply(input: PixelBuffer): PixelBuffer {
        if (vibrance == 0f && saturation == 0f) return input.copy(pixels = input.pixels.copyOf())
        return input.mapRgb { r, g, b ->
        val hsl = rgbToHsl(linearToSrgb(r), linearToSrgb(g), linearToSrgb(b))
        hsl[1] = (hsl[1] * (1f + saturation + vibrance * (1f - hsl[1]))).coerceIn(0f, 1f)
        val rgb = hslToRgb(hsl[0], hsl[1], hsl[2]); floatArrayOf(srgbToLinear(rgb[0]), srgbToLinear(rgb[1]), srgbToLinear(rgb[2]))
        }
    }
}

data class LutOperation(val lutId: String, val strength: Float) : EditOperation {
    override val type = "lut"
    init {
        require(LUT_ID_REGEX.matches(lutId)) { "LUT id must be a SHA-256 hash" }
        require(strength.isFinite() && strength in 0f..1f) { "LUT strength must be 0..1" }
    }
    // Applying a LUT requires a resolver; the recipe renderer supplies it. Direct application stays lossless.
    override fun apply(input: PixelBuffer) = input.copy(pixels = input.pixels.copyOf())
}

// The renderer passes [out] so a picture's millions of pixels allocate nothing; Android has no escape analysis.
private fun rgbToHsl(r: Float, g: Float, b: Float, out: FloatArray = FloatArray(3)): FloatArray {
    val max = max(r, max(g, b)); val min = min(r, min(g, b)); val lightness = (max + min) / 2f
    if (max == min) { out[0] = 0f; out[1] = 0f; out[2] = lightness; return out }
    val difference = max - min
    val saturation = difference / (1f - abs(2f * lightness - 1f))
    val hue = when (max) { r -> 60f * (((g - b) / difference) % 6f); g -> 60f * ((b - r) / difference + 2f); else -> 60f * ((r - g) / difference + 4f) }
    out[0] = (hue + 360f) % 360f; out[1] = saturation; out[2] = lightness
    return out
}

private fun hslToRgb(h: Float, s: Float, l: Float, out: FloatArray = FloatArray(3)): FloatArray {
    val chroma = (1f - abs(2f * l - 1f)) * s; val x = chroma * (1f - abs((h / 60f) % 2f - 1f)); val m = l - chroma / 2f
    when (floor(h / 60f).toInt() % 6) { 0 -> { out[0] = chroma; out[1] = x; out[2] = 0f }; 1 -> { out[0] = x; out[1] = chroma; out[2] = 0f }; 2 -> { out[0] = 0f; out[1] = chroma; out[2] = x }; 3 -> { out[0] = 0f; out[1] = x; out[2] = chroma }; 4 -> { out[0] = x; out[1] = 0f; out[2] = chroma }; else -> { out[0] = chroma; out[1] = 0f; out[2] = x } }
    for (channel in 0..2) out[channel] += m
    return out
}

data class UnknownOperation(val operationType: String, val canonicalJson: String) : EditOperation {
    override val type = operationType
    override fun apply(input: PixelBuffer) = input
}

/** Allocation-free fast path for the renderer's common color operations. */
internal fun EditOperation.applyPixel(source: FloatArray, destination: FloatArray) {
    source.copyInto(destination)
    when (this) {
        is ExposureOperation -> {
            if (ev == 0f) return
            val multiplier = 2f.pow(ev)
            for (channel in 0..2) destination[channel] *= multiplier
        }
        is ContrastOperation -> {
            if (factor == 1f) return
            for (channel in 0..2) destination[channel] = (destination[channel] - 0.18f) * factor + 0.18f
        }
        is WhiteBalanceOperation -> {
            if (temperature == 0f && tint == 0f) return
            destination[0] *= 2f.pow(temperature)
            destination[1] *= 2f.pow(-tint * 0.5f)
            destination[2] *= 2f.pow(-temperature)
        }
        is LevelsOperation -> {
            if (black.all { it == 0f } && white.all { it == 1f } && gamma.all { it == 1f }) return
            for (channel in 0..2) destination[channel] = ((destination[channel] - black[channel]) / (white[channel] - black[channel])).coerceIn(0f, 1f).pow(1f / gamma[channel])
        }
        is CurvesOperation -> {
            if (listOf(master, red, green, blue).all { it == IDENTITY_CURVE }) return
            destination[0] = curve(curve(destination[0], master), red)
            destination[1] = curve(curve(destination[1], master), green)
            destination[2] = curve(curve(destination[2], master), blue)
        }
        is LocalAdjustmentOperation -> apply(PixelBuffer(1, 1, source.copyOf())).pixels.copyInto(destination)
        is HealOperation -> source.copyInto(destination)
        else -> apply(PixelBuffer(1, 1, source.copyOf())).pixels.copyInto(destination)
    }
}

/** Pixel operation whose constants and lookup data are built once for an entire render. */
internal fun interface PreparedPixelOperation {
    fun apply(source: FloatArray, destination: FloatArray)
}

internal fun EditOperation.preparePixelOperation(
    lutResolver: LutResolver? = null,
    onMissingLut: (String) -> Unit = {}
): PreparedPixelOperation = when (this) {
    is ExposureOperation -> {
        val multiplier = 2f.pow(ev)
        PreparedPixelOperation { source, destination ->
            source.copyInto(destination)
            if (ev != 0f) for (channel in 0..2) destination[channel] *= multiplier
        }
    }
    is ContrastOperation -> PreparedPixelOperation { source, destination ->
        source.copyInto(destination)
        if (factor != 1f) for (channel in 0..2) {
            destination[channel] = (destination[channel] - 0.18f) * factor + 0.18f
        }
    }
    is WhiteBalanceOperation -> {
        val multipliers = floatArrayOf(2f.pow(temperature), 2f.pow(-tint * 0.5f), 2f.pow(-temperature))
        PreparedPixelOperation { source, destination ->
            source.copyInto(destination)
            if (temperature != 0f || tint != 0f) {
                for (channel in 0..2) destination[channel] *= multipliers[channel]
            }
        }
    }
    is LevelsOperation -> {
        val identity = black.all { it == 0f } && white.all { it == 1f } && gamma.all { it == 1f }
        val lookup = if (identity) emptyArray<FloatLookupTable>() else Array(3) { channel ->
            val exponent = 1f / gamma[channel]
            val exactLowerFraction = when {
                gamma[channel] <= 1f -> 0f
                gamma[channel] <= 2f -> 0.02f
                else -> 1f
            }
            FloatLookupTable(black[channel], white[channel], exactLowerFraction) { value ->
                ((value - black[channel]) / (white[channel] - black[channel]))
                    .coerceIn(0f, 1f).pow(exponent)
            }
        }
        PreparedPixelOperation { source, destination ->
            source.copyInto(destination)
            if (!identity) for (channel in 0..2) destination[channel] = lookup[channel][destination[channel]]
        }
    }
    is CurvesOperation -> {
        val identity = listOf(master, red, green, blue).all { it == IDENTITY_CURVE }
        val lookup = if (identity) emptyArray<FloatLookupTable>() else arrayOf(
            buildCurveLookup(master), buildCurveLookup(red), buildCurveLookup(green), buildCurveLookup(blue)
        )
        PreparedPixelOperation { source, destination ->
            source.copyInto(destination)
            if (!identity) for (channel in 0..2) {
                destination[channel] = lookup[channel + 1][lookup[0][destination[channel]]]
            }
        }
    }
    is LutOperation -> {
        val lut = if (strength == 0f) null else lutResolver?.resolve(lutId)
        if (strength != 0f && lut == null) onMissingLut(lutId)
        val mapped = FloatArray(3)
        PreparedPixelOperation { source, destination ->
            source.copyInto(destination)
            if (lut != null && strength != 0f) {
                val red = linearToSrgb(source[0])
                val green = linearToSrgb(source[1])
                val blue = linearToSrgb(source[2])
                lut.sample(red, green, blue, mapped)
                destination[0] = srgbToLinear(red + (mapped[0] - red) * strength)
                destination[1] = srgbToLinear(green + (mapped[1] - green) * strength)
                destination[2] = srgbToLinear(blue + (mapped[2] - blue) * strength)
            }
        }
    }
    is ToneOperation -> {
        // Both factors depend on luminance only; tables over 0..1 keep the per-pixel cost at one luminance.
        val multiplier = if (isIdentity) null else FloatLookupTable(0f, 1f, 0.02f, ::multiplierAt)
        val offset = if (isIdentity) null else FloatLookupTable(0f, 1f, 0.02f, ::offsetAt)
        PreparedPixelOperation { source, destination ->
            source.copyInto(destination)
            if (multiplier != null && offset != null) {
                val luminance = linearLuminance(source[0], source[1], source[2])
                val gain = multiplier[luminance]
                val lift = offset[luminance]
                for (channel in 0..2) destination[channel] = source[channel] * gain + lift
            }
        }
    }
    // Same arithmetic as apply(), without its per-pixel buffers: these two dominated the viewer's render.
    is HslOperation -> {
        val identity = ranges.all { it == HslAdjustment() }
        val hues = FloatArray(8) { ranges[it].hueDegrees }
        val saturations = FloatArray(8) { ranges[it].saturation }
        val lightnesses = FloatArray(8) { ranges[it].lightness }
        val hsl = FloatArray(3)
        PreparedPixelOperation { source, destination ->
            source.copyInto(destination)
            if (!identity) {
                rgbToHsl(linearToSrgb(source[0]), linearToSrgb(source[1]), linearToSrgb(source[2]), hsl)
                var hueShift = 0f; var saturation = 0f; var lightness = 0f
                for (index in 0 until 8) {
                    val distance = abs(((hsl[0] - index * 45f + 540f) % 360f) - 180f)
                    val weight = (1f - distance / 45f).coerceAtLeast(0f)
                    hueShift += hues[index] * weight; saturation += saturations[index] * weight; lightness += lightnesses[index] * weight
                }
                hslToRgb((hsl[0] + hueShift + 360f) % 360f, (hsl[1] + saturation).coerceIn(0f, 1f), (hsl[2] + lightness).coerceIn(0f, 1f), hsl)
                for (channel in 0..2) destination[channel] = srgbToLinear(hsl[channel])
            }
        }
    }
    is VibranceSaturationOperation -> {
        val hsl = FloatArray(3)
        PreparedPixelOperation { source, destination ->
            source.copyInto(destination)
            if (vibrance != 0f || saturation != 0f) {
                rgbToHsl(linearToSrgb(source[0]), linearToSrgb(source[1]), linearToSrgb(source[2]), hsl)
                hsl[1] = (hsl[1] * (1f + saturation + vibrance * (1f - hsl[1]))).coerceIn(0f, 1f)
                hslToRgb(hsl[0], hsl[1], hsl[2], hsl)
                for (channel in 0..2) destination[channel] = srgbToLinear(hsl[channel])
            }
        }
    }
    is ColorGradingOperation -> {
        val tints = tints()
        val rgb = FloatArray(3)
        PreparedPixelOperation { source, destination ->
            source.copyInto(destination)
            if (!isIdentity) {
                grade(source[0], source[1], source[2], tints, rgb)
                rgb.copyInto(destination)
            }
        }
    }
    else -> PreparedPixelOperation { source, destination -> applyPixel(source, destination) }
}

internal fun buildCurveLookup(points: List<CurvePoint>): FloatLookupTable {
    val evaluator = CurveEvaluator(points)
    return FloatLookupTable(points.first().x, points.last().x, evaluate = evaluator::evaluate)
}

internal class FloatLookupTable(
    internal val minimum: Float,
    internal val maximum: Float,
    private val exactLowerFraction: Float = 0f,
    private val evaluate: (Float) -> Float
) {
    init { require(exactLowerFraction in 0f..1f) }

    internal val values = FloatArray(LOOKUP_TABLE_SIZE) { index ->
        evaluate(minimum + (maximum - minimum) * index / (LOOKUP_TABLE_SIZE - 1))
    }

    operator fun get(value: Float): Float {
        if (value <= minimum) return values.first()
        if (value >= maximum) return values.last()
        val normalized = (value - minimum) / (maximum - minimum)
        if (normalized < exactLowerFraction) return evaluate(value)
        val position = normalized * (LOOKUP_TABLE_SIZE - 1)
        val index = position.toInt().coerceAtMost(values.lastIndex - 1)
        val fraction = position - index
        return values[index] + (values[index + 1] - values[index]) * fraction
    }
}

private const val LOOKUP_TABLE_SIZE = 4096
