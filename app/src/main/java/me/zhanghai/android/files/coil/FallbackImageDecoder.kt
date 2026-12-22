/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.coil

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Size
import androidx.core.graphics.drawable.toDrawable
import coil.ImageLoader
import coil.decode.DecodeResult
import coil.decode.Decoder
import coil.fetch.SourceResult
import coil.request.Options
import coil.size.Scale
import com.awxkee.jxlcoder.JxlCoder
import com.radzivon.bartoshyk.avif.coder.Coder
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okio.BufferedSource
import java.io.IOException
import kotlin.math.max

/**
 * Coil 2 decoder for HEIF/AVIF. It yields to Coil's platform decoder whenever BitmapFactory can
 * decode a small sample; the bundled native library is only used for a platform decode gap.
 */
class HeifAvifFallbackDecoder private constructor(
    private val source: SourceResult,
    private val options: Options
) : Decoder {
    // A probe permit is held through the decode, so at most four whole files are in memory at once.
    override suspend fun decode(): DecodeResult? = FALLBACK_PROBES.withPermit {
        val bytes = runInterruptible { source.source.source().readForNativeDecode() }
            ?: return@withPermit null

        FALLBACK_DECODES.withPermit { runInterruptible {
            val coder = Coder()
            val transform = readAvifTransform(bytes)
            // The size and the decode are in coded orientation, the box Coil asks for is upright.
            val sideways = transform != null && transform.quarterTurns % 2 == 1
            val coded = runCatching { coder.getSize(bytes) }.getOrNull()
            val (width, height) = options.fallbackBox(coded?.let { if (sideways) Size(it.height, it.width) else it })
                .let { if (sideways) it.second to it.first else it }
            var bitmap = coder.decodeSampled(bytes, width, height, scaleMode = options.scale.toAvifScaleMode())
            if (transform != null) bitmap = bitmap.withAvifTransform(transform)
            DecodeResult(bitmap.toDrawable(options.context.resources), true)
        } }
    }

    class Factory : Decoder.Factory {
        override fun create(
            result: SourceResult,
            options: Options,
            imageLoader: ImageLoader
        ): Decoder? {
            val header = result.source.source().readFormatHeader()
            return when (probeFallbackImageFormat(header)) {
                FallbackImageFormat.HEIF, FallbackImageFormat.AVIF ->
                    HeifAvifFallbackDecoder(result, options)
                else -> null
            }
        }
    }
}

/** Coil 2 decoder for JPEG XL, with the same platform-first contract as the HEIF/AVIF decoder. */
class JxlFallbackDecoder private constructor(
    private val source: SourceResult,
    private val options: Options
) : Decoder {
    // A probe permit is held through the decode, so at most four whole files are in memory at once.
    override suspend fun decode(): DecodeResult? = FALLBACK_PROBES.withPermit {
        val bytes = runInterruptible { source.source.source().readForNativeDecode() }
            ?: return@withPermit null

        FALLBACK_DECODES.withPermit { runInterruptible {
            val (width, height) = options.fallbackBox(runCatching { JxlCoder.getSize(bytes) }.getOrNull())
            val bitmap = JxlCoder.decodeSampled(bytes, width, height, scaleMode = options.scale.toJxlScaleMode())
            DecodeResult(bitmap.toDrawable(options.context.resources), true)
        } }
    }

    class Factory : Decoder.Factory {
        override fun create(
            result: SourceResult,
            options: Options,
            imageLoader: ImageLoader
        ): Decoder? {
            val header = result.source.source().readFormatHeader()
            return if (probeFallbackImageFormat(header) == FallbackImageFormat.JPEG_XL) {
                JxlFallbackDecoder(result, options)
            } else null
        }
    }
}

/** A bounded real decode catches devices that recognize a container but cannot decode its codec. */
private fun platformCanDecode(bytes: ByteArray): Boolean {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sampleSize = 1
        val longEdge = max(bounds.outWidth, bounds.outHeight)
        while (longEdge > 0 && longEdge / sampleSize > PLATFORM_PROBE_EDGE_PX) sampleSize *= 2
        val bitmap = BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = if (longEdge > 0) sampleSize else UNKNOWN_PLATFORM_PROBE_SAMPLE_SIZE
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        ) ?: return false
        bitmap.recycle()
        true
    } catch (_: Exception) {
        false
    }
}

private fun Options.fallbackBox(picture: android.util.Size?): Pair<Int, Int> = fallbackBox(
    size.widthPx(scale) { FALLBACK_EDGE_CAP_PX }, size.heightPx(scale) { FALLBACK_EDGE_CAP_PX },
    picture?.width ?: 0, picture?.height ?: 0
)

/**
 * The native decoders scale to the box in both directions and decode the whole picture first: the box never exceeds
 * the picture (a 1200 px JPEG XL stays 1200 px), and a picture claiming more than [FALLBACK_MAX_PIXELS] is refused.
 */
internal fun fallbackBox(boxWidth: Int, boxHeight: Int, pictureWidth: Int, pictureHeight: Int): Pair<Int, Int> {
    if (pictureWidth <= 0 || pictureHeight <= 0) return boxWidth to boxHeight
    if (pictureWidth.toLong() * pictureHeight > FALLBACK_MAX_PIXELS) throw IOException("Picture too large to decode")
    return minOf(boxWidth, pictureWidth) to minOf(boxHeight, pictureHeight)
}

private fun Scale.toAvifScaleMode() = when (this) {
    Scale.FILL -> com.radzivon.bartoshyk.avif.coder.ScaleMode.FILL
    Scale.FIT -> com.radzivon.bartoshyk.avif.coder.ScaleMode.FIT
}

private fun Scale.toJxlScaleMode() = when (this) {
    Scale.FILL -> com.awxkee.jxlcoder.ScaleMode.FILL
    Scale.FIT -> com.awxkee.jxlcoder.ScaleMode.FIT
}

private fun BufferedSource.readFormatHeader(): ByteArray {
    val peek = peek()
    peek.request(FORMAT_PROBE_BYTES)
    return peek.readByteArray(minOf(peek.buffer.size, FORMAT_PROBE_BYTES))
}

/** The whole file, when the platform cannot decode it; null leaves the source untouched for Coil's own decoder. */
internal fun BufferedSource.readForNativeDecode(): ByteArray? {
    val bytes = readBoundedBytes().takeUnless(::platformCanDecode) ?: return null
    // The peek left the whole file in the source's buffer too; no other decoder reads it now.
    buffer.clear()
    return bytes
}

/** The whole file goes to the native decoder, so a huge or endless source is refused instead of filling the heap. */
private fun BufferedSource.readBoundedBytes(): ByteArray {
    val peek = peek()
    if (peek.request(MAX_FALLBACK_INPUT_BYTES + 1)) throw IOException("Picture file too large to decode")
    return peek.readByteArray()
}

// Coil's decode limit does not cover these native decoders, and each holds the whole file plus a full decode: a
// folder of large JPEG XL files decodes two at a time instead of all at once. The platform probe stays unlimited.
private val FALLBACK_DECODES = Semaphore(2)
// The whole file is read for the platform probe: at most as many at once as Coil's own BitmapFactory decoder runs.
private val FALLBACK_PROBES = Semaphore(4)

private const val FORMAT_PROBE_BYTES = 64L
private const val MAX_FALLBACK_INPUT_BYTES = 100L * 1024 * 1024
// Never Size.ORIGINAL: at most this long on each edge (≈ 64 MiB as ARGB_8888), whatever the file claims.
private const val FALLBACK_EDGE_CAP_PX = 4096
// 100 MP: larger than any camera picture, far below the ≈ 2 GB a crafted 22000 × 22000 file would take natively.
private const val FALLBACK_MAX_PIXELS = 100_000_000L
private const val PLATFORM_PROBE_EDGE_PX = 256
private const val UNKNOWN_PLATFORM_PROBE_SAMPLE_SIZE = 64

/** Turns [AvifTransform.quarterTurns] anticlockwise, then mirrors, as HEIF orders 'irot' before 'imir'. */
internal fun Bitmap.withAvifTransform(transform: AvifTransform): Bitmap {
    val matrix = Matrix().apply {
        postRotate(-90f * transform.quarterTurns)
        when (transform.mirrorAxis) {
            0 -> postScale(-1f, 1f)
            1 -> postScale(1f, -1f)
        }
    }
    return Bitmap.createBitmap(this, 0, 0, width, height, matrix, false).also { if (it !== this) recycle() }
}
