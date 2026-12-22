/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class BuiltInLook(val key: String, val lutId: String)

/** Content-addressed app-private storage for imported and generated .cube LUTs. */
class LutStore(private val directory: File) : LutResolver {
    private val cache = ConcurrentHashMap<String, CubeLut>()

    fun import(input: InputStream): String {
        val bytes = input.use { it.readCubeBytes() }
        CubeLutParser.parse(bytes)
        return store(bytes)
    }

    fun ensureBuiltInLooks(): List<BuiltInLook> = BuiltInLookGenerator.keys.map { key ->
        val bytes = BuiltInLookGenerator.generate(key)
        BuiltInLook(key, store(bytes))
    }

    override fun resolve(lutId: String): CubeLut? {
        if (!LUT_ID_REGEX.matches(lutId)) return null
        cache[lutId]?.let { return it }
        val file = File(directory, "$lutId.cube")
        if (!file.isFile) return null
        return runCatching { CubeLutParser.parse(file.readBytes()) }.getOrNull()?.also { cache[lutId] = it }
    }

    fun contains(lutId: String) = resolve(lutId) != null

    private fun store(bytes: ByteArray): String {
        val id = sha256(bytes)
        directory.mkdirs()
        val file = File(directory, "$id.cube")
        if (!file.exists()) {
            val temporary = File.createTempFile("lut-", ".tmp", directory)
            try {
                temporary.outputStream().use { it.write(bytes) }
                if (!temporary.renameTo(file) && !file.exists()) {
                    throw IllegalStateException("Could not store LUT")
                }
            } finally {
                temporary.delete()
            }
        }
        return id
    }
}

/** Six original 17^3 looks. Formulas operate on display/sRGB values and are intentionally simple. */
object BuiltInLookGenerator {
    val keys = listOf("warm", "cool", "faded", "contrast", "mono", "film")

    fun generate(key: String): ByteArray {
        require(key in keys)
        val size = 17
        val text = StringBuilder("TITLE \"").append(key).append("\"\nLUT_3D_SIZE 17\n")
        for (blueIndex in 0 until size) for (greenIndex in 0 until size) for (redIndex in 0 until size) {
            val red = redIndex / (size - 1f)
            val green = greenIndex / (size - 1f)
            val blue = blueIndex / (size - 1f)
            val rgb = formula(key, red, green, blue)
            text.append(String.format(Locale.US, "%.6f %.6f %.6f\n", rgb[0], rgb[1], rgb[2]))
        }
        return text.toString().toByteArray(Charsets.UTF_8)
    }

    private fun formula(key: String, red: Float, green: Float, blue: Float): FloatArray = when (key) {
        "warm" -> floatArrayOf(red * 1.10f + .02f, green * 1.015f, blue * .88f)
        "cool" -> floatArrayOf(red * .90f, green * 1.01f, blue * 1.12f + .015f)
        "faded" -> floatArrayOf(fade(red), fade(green), fade(blue))
        "contrast" -> floatArrayOf(contrast(red, 1.28f), contrast(green, 1.28f), contrast(blue, 1.28f))
        "mono" -> {
            val luminance = .2126f * red + .7152f * green + .0722f * blue
            floatArrayOf(luminance, luminance, luminance)
        }
        else -> {
            val luminance = .2126f * red + .7152f * green + .0722f * blue
            val saturation = .82f
            floatArrayOf(
                filmCurve(luminance + (red - luminance) * saturation) * 1.06f + .01f,
                filmCurve(luminance + (green - luminance) * saturation) * .99f,
                filmCurve(luminance + (blue - luminance) * saturation) * .90f + .02f
            )
        }
    }.also { values -> for (index in values.indices) values[index] = values[index].coerceIn(0f, 1f) }

    private fun fade(value: Float) = .09f + value * .82f
    private fun contrast(value: Float, amount: Float) = (value - .5f) * amount + .5f
    private fun filmCurve(value: Float): Float {
        val x = value.coerceIn(0f, 1f)
        return .035f + .94f * x * x * (3f - 2f * x)
    }
}

private fun InputStream.readCubeBytes(): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var total = 0
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        total += count
        require(total <= MAX_CUBE_FILE_BYTES) { ".cube file is larger than 12 MiB" }
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}

private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes)
    .joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xff) }

internal val LUT_ID_REGEX = Regex("[0-9a-f]{64}")
