/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.math.floor

/** A parsed IRIDAS .cube 3D lookup table, in the file format's display/sRGB colour space. */
data class CubeLut(
    val size: Int,
    val values: FloatArray,
    val domainMinimum: FloatArray = floatArrayOf(0f, 0f, 0f),
    val domainMaximum: FloatArray = floatArrayOf(1f, 1f, 1f),
    val title: String? = null
) {
    init {
        require(size in MIN_CUBE_LUT_SIZE..MAX_CUBE_LUT_SIZE)
        require(values.size == size * size * size * 3)
        require(values.all(Float::isFinite))
        require(domainMinimum.size == 3 && domainMaximum.size == 3)
        require((0..2).all {
            domainMinimum[it].isFinite() && domainMaximum[it].isFinite() &&
                domainMaximum[it] > domainMinimum[it]
        })
    }

    /** Trilinear interpolation. The .cube ordering has red changing fastest, then green, then blue. */
    fun sample(red: Float, green: Float, blue: Float, destination: FloatArray) {
        require(destination.size >= 3)
        val redPosition = position(red, 0)
        val greenPosition = position(green, 1)
        val bluePosition = position(blue, 2)
        val redLower = floor(redPosition).toInt().coerceAtMost(size - 2)
        val greenLower = floor(greenPosition).toInt().coerceAtMost(size - 2)
        val blueLower = floor(bluePosition).toInt().coerceAtMost(size - 2)
        val redFraction = redPosition - redLower
        val greenFraction = greenPosition - greenLower
        val blueFraction = bluePosition - blueLower
        destination.fill(0f, 0, 3)
        for (blueCorner in 0..1) for (greenCorner in 0..1) for (redCorner in 0..1) {
            val weight = cornerWeight(redFraction, redCorner) *
                cornerWeight(greenFraction, greenCorner) * cornerWeight(blueFraction, blueCorner)
            val offset = (((blueLower + blueCorner) * size + greenLower + greenCorner) * size +
                redLower + redCorner) * 3
            for (channel in 0..2) destination[channel] += values[offset + channel] * weight
        }
    }

    private fun position(value: Float, channel: Int): Float =
        ((value - domainMinimum[channel]) / (domainMaximum[channel] - domainMinimum[channel]))
            .coerceIn(0f, 1f) * (size - 1)

    private fun cornerWeight(fraction: Float, upper: Int) = if (upper == 0) 1f - fraction else fraction
}

object CubeLutParser {
    fun parse(input: InputStream): CubeLut = parse(readLimited(input))

    fun parse(bytes: ByteArray): CubeLut {
        require(bytes.size <= MAX_CUBE_FILE_BYTES) { ".cube file is larger than 12 MiB" }
        val text = bytes.toString(Charsets.UTF_8)
        var title: String? = null
        var size: Int? = null
        var domainMinimum = floatArrayOf(0f, 0f, 0f)
        var domainMaximum = floatArrayOf(1f, 1f, 1f)
        // Allocated once the size is known; a value beyond it ends the parse instead of being collected first.
        var values: FloatArray? = null
        var count = 0
        var dataStarted = false
        text.lineSequence().forEachIndexed { index, sourceLine ->
            val line = sourceLine.substringBefore('#').trim()
            if (line.isEmpty()) return@forEachIndexed
            val keyword = line.substringBefore(' ').substringBefore('\t').uppercase()
            when (keyword) {
                "TITLE" -> {
                    require(!dataStarted) { "TITLE after LUT data at line ${index + 1}" }
                    val raw = line.substring(keyword.length).trim()
                    require(raw.length >= 2 && raw.first() == '"' && raw.last() == '"') {
                        "Invalid TITLE at line ${index + 1}"
                    }
                    title = raw.substring(1, raw.lastIndex)
                }
                "LUT_1D_SIZE" -> throw IllegalArgumentException("1D LUTs are not supported")
                "LUT_3D_SIZE" -> {
                    require(!dataStarted && size == null) { "Duplicate or late LUT_3D_SIZE" }
                    val parts = tokens(line)
                    require(parts.size == 2) { "Invalid LUT_3D_SIZE at line ${index + 1}" }
                    size = parts[1].toIntOrNull()?.also {
                        require(it in MIN_CUBE_LUT_SIZE..MAX_CUBE_LUT_SIZE) { "LUT size must be 2..65" }
                    } ?: throw IllegalArgumentException("Invalid LUT size at line ${index + 1}")
                }
                // DaVinci Resolve's form of the domain: one range for all three channels.
                "LUT_3D_INPUT_RANGE" -> {
                    require(!dataStarted) { "$keyword after LUT data at line ${index + 1}" }
                    val parts = tokens(line)
                    require(parts.size == 3) { "Invalid LUT_3D_INPUT_RANGE at line ${index + 1}" }
                    val (low, high) = parts.drop(1).map {
                        it.toFloatOrNull()?.takeIf(Float::isFinite)
                            ?: throw IllegalArgumentException("Invalid LUT_3D_INPUT_RANGE at line ${index + 1}")
                    }
                    domainMinimum = floatArrayOf(low, low, low)
                    domainMaximum = floatArrayOf(high, high, high)
                }
                "DOMAIN_MIN", "DOMAIN_MAX" -> {
                    require(!dataStarted) { "$keyword after LUT data at line ${index + 1}" }
                    val parsed = parseTriple(line, index)
                    if (keyword == "DOMAIN_MIN") domainMinimum = parsed else domainMaximum = parsed
                }
                else -> {
                    val cubeSize = requireNotNull(size) { "LUT data before LUT_3D_SIZE at line ${index + 1}" }
                    val target = values ?: FloatArray(cubeSize * cubeSize * cubeSize * 3).also { values = it }
                    require(count < target.size) { "More LUT values than LUT_3D_SIZE allows at line ${index + 1}" }
                    parseTriple(line, index).copyInto(target, count)
                    count += 3
                    dataStarted = true
                }
            }
        }
        val cubeSize = requireNotNull(size) { "Missing LUT_3D_SIZE" }
        require((0..2).all { domainMaximum[it] > domainMinimum[it] }) { "Invalid LUT domain" }
        val expected = cubeSize * cubeSize * cubeSize * 3
        require(count == expected) { "Expected $expected LUT values, found $count" }
        return CubeLut(cubeSize, values!!, domainMinimum, domainMaximum, title)
    }

    private fun parseTriple(line: String, index: Int): FloatArray {
        val parts = tokens(line)
        val start = if (parts.first().firstOrNull()?.let { it.isLetter() } == true) 1 else 0
        require(parts.size - start == 3) { "Expected three numbers at line ${index + 1}" }
        return FloatArray(3) { channel ->
            parts[start + channel].toFloatOrNull()?.also {
                require(it.isFinite()) { "Non-finite number at line ${index + 1}" }
            } ?: throw IllegalArgumentException("Invalid number at line ${index + 1}")
        }
    }

    private fun tokens(line: String) = line.split(Regex("\\s+")).filter(String::isNotEmpty)

    private fun readLimited(input: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= MAX_CUBE_FILE_BYTES) { ".cube file is larger than 12 MiB" }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }
}

fun interface LutResolver {
    fun resolve(lutId: String): CubeLut?
}

const val MIN_CUBE_LUT_SIZE = 2
const val MAX_CUBE_LUT_SIZE = 65
// A 65³ LUT with six decimals per value is about 7 MB.
const val MAX_CUBE_FILE_BYTES = 12 * 1024 * 1024
