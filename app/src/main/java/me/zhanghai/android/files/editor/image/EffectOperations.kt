/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Tone shapes four luminance bands. Shadows and highlights are exposure gains weighted by smooth bumps around
 * 20 % and 80 % perceptual grey, so black and white stay put. Blacks and whites move the end points with a neutral
 * offset, so lifted blacks do not turn into saturated noise. All four values run from -1 to 1.
 */
data class ToneOperation(
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val whites: Float = 0f,
    val blacks: Float = 0f
) : EditOperation {
    override val type = "tone"
    val isIdentity get() = highlights == 0f && shadows == 0f && whites == 0f && blacks == 0f

    /** Multiplier for shadows and highlights at a linear luminance (clamped to 0..1 before the lookup). */
    fun multiplierAt(luminance: Float): Float {
        val l = linearToSrgb(luminance).coerceIn(0f, 1f)
        // Bumps peaking near 20 % and 80 % with a quick falloff, so each band leaves the other half nearly alone.
        val shadowWeight = l * (1f - l) * (1f - l) * (1f - l) * (1f - l) * 12.2f
        val highlightWeight = l * l * l * l * (1f - l) * 12.2f
        return 2f.pow(TONE_BAND_EV * (shadows * shadowWeight + highlights * highlightWeight))
    }

    /** Neutral offset for blacks and whites at a linear luminance (clamped to 0..1 before the lookup). */
    fun offsetAt(luminance: Float): Float {
        val clamped = luminance.coerceIn(0f, 1f)
        val l = linearToSrgb(clamped)
        val shifted = l + TONE_END_SHIFT * (blacks * (1f - l) * (1f - l) * (1f - l) + whites * l * l * l)
        return srgbToLinear(shifted.coerceIn(0f, 1f)) - clamped
    }

    override fun apply(input: PixelBuffer): PixelBuffer {
        if (isIdentity) return input.copy(pixels = input.pixels.copyOf())
        return input.mapRgb { r, g, b ->
            val luminance = linearLuminance(r, g, b)
            val multiplier = multiplierAt(luminance)
            val offset = offsetAt(luminance)
            floatArrayOf(r * multiplier + offset, g * multiplier + offset, b * multiplier + offset)
        }
    }
}

/** Darkens (negative) or brightens (positive) the corners; midpoint and feather describe where the falloff sits. */
data class VignetteOperation(val amount: Float, val midpoint: Float = .5f, val feather: Float = .5f) : EditOperation {
    override val type = "vignette"

    /** Exposure change in EV for the pixel centre at (x, y) of a width × height frame. */
    fun exposureAt(x: Double, y: Double, width: Int, height: Int): Float {
        val nx = (x + .5) / width * 2.0 - 1.0
        val ny = (y + .5) / height * 2.0 - 1.0
        val distance = (sqrt(nx * nx + ny * ny) / sqrt(2.0)).toFloat()
        val half = maxOf(.01f, feather * .5f)
        val t = ((distance - (midpoint - half)) / (2f * half)).coerceIn(0f, 1f)
        val smooth = t * t * (3f - 2f * t)
        return amount * VIGNETTE_EV * smooth
    }

    override fun apply(input: PixelBuffer): PixelBuffer {
        if (amount == 0f) return input.copy(pixels = input.pixels.copyOf())
        val output = input.pixels.copyOf()
        for (y in 0 until input.height) for (x in 0 until input.width) {
            val multiplier = 2f.pow(exposureAt(x.toDouble(), y.toDouble(), input.width, input.height))
            val offset = (y * input.width + x) * 4
            for (channel in 0..2) output[offset + channel] *= multiplier
        }
        return PixelBuffer(input.width, input.height, output)
    }
}

/** Film-like grain from a deterministic hash of the pixel cell; strongest in the midtones, absent in black and white. */
data class GrainOperation(val amount: Float, val size: Float = 1f) : EditOperation {
    override val type = "grain"

    fun offsetAt(x: Double, y: Double, luminance: Float): Float {
        val l = linearToSrgb(luminance).coerceIn(0f, 1f)
        val noise = grainNoise(floor(x / size).toInt(), floor(y / size).toInt())
        return amount * GRAIN_STRENGTH * noise * l * (1f - l) * 4f
    }

    override fun apply(input: PixelBuffer): PixelBuffer {
        if (amount == 0f) return input.copy(pixels = input.pixels.copyOf())
        val output = input.pixels.copyOf()
        for (y in 0 until input.height) for (x in 0 until input.width) {
            val offset = (y * input.width + x) * 4
            val grain = offsetAt(x.toDouble(), y.toDouble(), linearLuminance(output[offset], output[offset + 1], output[offset + 2]))
            for (channel in 0..2) output[offset + channel] += grain
        }
        return PixelBuffer(input.width, input.height, output)
    }
}

/**
 * Unsharp mask over a box neighbourhood, edges clamped. [radius] runs from 1 (the 3×3 box) to 3 pixels; a fractional
 * radius gives the outer ring a partial weight, so the blur grows smoothly. [masking] protects flat areas: detail
 * smaller than a threshold that grows with it is sharpened less, so noise is not amplified while edges still are.
 */
data class SharpenOperation(val amount: Float, val radius: Float = 1f, val masking: Float = 0f) : EditOperation {
    override val type = "sharpen"
    // Checked before the weights below are sized from it: a crafted radius must not allocate.
    init { require(radius.isFinite() && radius in 1f..3f) { "Sharpen radius out of range" } }

    /** How far the neighbourhood reaches; the renderer caches twice this many rows plus two. */
    internal val extent: Int = if (radius % 1f == 0f) radius.toInt() else radius.toInt() + 1
    // Weight per offset -extent..extent; 1 inside the radius, its fraction on the outer ring.
    internal val weights = FloatArray(2 * extent + 1) { index ->
        if (kotlin.math.abs(index - extent) <= radius.toInt()) 1f else radius - radius.toInt()
    }
    internal val totalWeight = weights.sum().let { it * it }

    override fun apply(input: PixelBuffer): PixelBuffer {
        if (amount == 0f) return input.copy(pixels = input.pixels.copyOf())
        val output = input.pixels.copyOf()
        val source = FloatArray(4)
        val neighbour = FloatArray(4)
        for (y in 0 until input.height) for (x in 0 until input.width) {
            input.copyPixel(x, y, source)
            sharpenPixel(source, output, (y * input.width + x) * 4) { dx, dy ->
                input.copyPixel((x + dx).coerceIn(0, input.width - 1), (y + dy).coerceIn(0, input.height - 1), neighbour)
                neighbour
            }
        }
        return PixelBuffer(input.width, input.height, output)
    }

    /** Shared by the buffer path and the renderer so both sum the neighbourhood in the same order. */
    internal inline fun sharpenPixel(source: FloatArray, destination: FloatArray, offset: Int, read: (Int, Int) -> FloatArray) {
        var red = 0f; var green = 0f; var blue = 0f
        val reach = extent
        val weights = weights
        for (dy in -reach..reach) for (dx in -reach..reach) {
            val pixel = read(dx, dy)
            val weight = weights[dy + reach] * weights[dx + reach]
            red += pixel[0] * weight; green += pixel[1] * weight; blue += pixel[2] * weight
        }
        red /= totalWeight; green /= totalWeight; blue /= totalWeight
        var strength = amount * SHARPEN_STRENGTH
        if (masking > 0f) {
            val edge = kotlin.math.abs(linearLuminance(source[0], source[1], source[2]) - linearLuminance(red, green, blue))
            val t = (edge / (masking * SHARPEN_MASK_RANGE)).coerceAtMost(1f)
            strength *= t * t * (3f - 2f * t)
        }
        destination[offset] = source[0] + (source[0] - red) * strength
        destination[offset + 1] = source[1] + (source[1] - green) * strength
        destination[offset + 2] = source[2] + (source[2] - blue) * strength
        destination[offset + 3] = source[3]
    }
}

/**
 * Three-way colour grading: a tint per tone band (hue in degrees 0..360, amount 0..1). [balance] (-1..1) moves the
 * split between shadows and highlights, positive lets the highlight tint reach darker tones; [blend] (0..1) widens the
 * overlap between the bands. The tint only changes colour: every pixel keeps its luminance.
 */
data class ColorGradingOperation(
    val shadowsHue: Float = 0f,
    val shadowsAmount: Float = 0f,
    val midtonesHue: Float = 0f,
    val midtonesAmount: Float = 0f,
    val highlightsHue: Float = 0f,
    val highlightsAmount: Float = 0f,
    val balance: Float = 0f,
    val blend: Float = .5f
) : EditOperation {
    override val type = "color_grading"
    val isIdentity get() = shadowsAmount == 0f && midtonesAmount == 0f && highlightsAmount == 0f

    /** Grades one pixel into [out]; shared by the buffer path and the renderer. */
    internal fun grade(red: Float, green: Float, blue: Float, tints: FloatArray, out: FloatArray) {
        out[0] = red; out[1] = green; out[2] = blue
        val luminance = linearLuminance(red, green, blue)
        if (luminance <= 0f) return
        // Square roots space the tones about as the eye does and are cheap; the bands sit on this scale.
        val tone = sqrt(luminance)
        // Shadows hand over to midtones around pivot - .2, midtones to highlights around pivot + .2; blend sets how
        // gradually, never so wide that the two hand-overs overlap.
        val pivot = .5f - .25f * balance
        val width = .02f + .18f * blend
        val shadows = 1f - smoothStep(pivot - GRADING_BAND_OFFSET - width, pivot - GRADING_BAND_OFFSET + width, tone)
        val highlights = smoothStep(pivot + GRADING_BAND_OFFSET - width, pivot + GRADING_BAND_OFFSET + width, tone)
        val midtones = 1f - shadows - highlights
        for (channel in 0..2) {
            val shift = shadows * tints[channel] + midtones * tints[3 + channel] + highlights * tints[6 + channel]
            val root = sqrt(out[channel].coerceAtLeast(0f)) + shift
            out[channel] = root.coerceAtLeast(0f).let { it * it }
        }
        val graded = linearLuminance(out[0], out[1], out[2])
        if (graded > 0f) {
            val keep = luminance / graded
            for (channel in 0..2) out[channel] *= keep
        }
    }

    /** Per band, the tint direction scaled by its amount: a full-saturation hue minus its own luminance. */
    internal fun tints(): FloatArray {
        val tints = FloatArray(9)
        listOf(shadowsHue to shadowsAmount, midtonesHue to midtonesAmount, highlightsHue to highlightsAmount)
            .forEachIndexed { band, (hue, amount) ->
                val rgb = hueToRgb(hue)
                val luminance = linearLuminance(rgb[0], rgb[1], rgb[2])
                for (channel in 0..2) tints[band * 3 + channel] = (rgb[channel] - luminance) * amount * GRADING_STRENGTH
            }
        return tints
    }

    override fun apply(input: PixelBuffer): PixelBuffer {
        if (isIdentity) return input.copy(pixels = input.pixels.copyOf())
        val tints = tints()
        return input.mapRgb { r, g, b -> FloatArray(3).also { grade(r, g, b, tints, it) } }
    }
}

/** Fully saturated colour of [hue] degrees, components 0..1. */
internal fun hueToRgb(hue: Float): FloatArray {
    val h = ((hue % 360f) + 360f) % 360f / 60f
    val x = 1f - kotlin.math.abs(h % 2f - 1f)
    return when (h.toInt()) {
        0 -> floatArrayOf(1f, x, 0f); 1 -> floatArrayOf(x, 1f, 0f); 2 -> floatArrayOf(0f, 1f, x)
        3 -> floatArrayOf(0f, x, 1f); 4 -> floatArrayOf(x, 0f, 1f); else -> floatArrayOf(1f, 0f, x)
    }
}

private fun smoothStep(edge0: Float, edge1: Float, value: Float): Float {
    val t = ((value - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

internal fun linearLuminance(r: Float, g: Float, b: Float) = 0.2126f * r + 0.7152f * g + 0.0722f * b

/** Integer hash to a value in -1..1; the same cell always yields the same grain. */
internal fun grainNoise(x: Int, y: Int): Float {
    var h = x * 374761393 + y * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    h = h xor (h ushr 16)
    return (h and 0xffffff) / 8388607.5f - 1f
}

private const val TONE_BAND_EV = .8f
private const val TONE_END_SHIFT = .12f
private const val VIGNETTE_EV = 2f
private const val GRAIN_STRENGTH = .1f
// Shift of the square-rooted channels at full amount; strong but short of turning grey into a pure hue.
private const val GRADING_STRENGTH = .2f
private const val GRADING_BAND_OFFSET = .2f
internal const val SHARPEN_STRENGTH = 1.5f
// Luminance detail (linear) below which full masking holds sharpening back; noise sits well under it, edges above.
private const val SHARPEN_MASK_RANGE = .05f
