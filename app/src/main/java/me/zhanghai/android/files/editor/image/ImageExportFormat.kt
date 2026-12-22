/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import android.graphics.Bitmap

enum class ImageExportFormat { JPEG, PNG, WEBP }

internal val ImageExportFormat.extension: String
    get() = when (this) {
        ImageExportFormat.JPEG -> "jpg"
        ImageExportFormat.PNG -> "png"
        ImageExportFormat.WEBP -> "webp"
    }

/**
 * PNG stays lossless, and a [transparent] picture (WebP, AVIF, HEIC can be) becomes PNG, as JPEG would turn its clear
 * parts black; every other decoded editor source is exported as broadly compatible JPEG.
 */
internal fun imageExportFormat(header: ByteArray, transparent: Boolean = false): ImageExportFormat =
    if (transparent || header.isPngHeader()) {
        ImageExportFormat.PNG
    } else {
        ImageExportFormat.JPEG
    }

internal fun ByteArray.isPngHeader(): Boolean =
    size >= PNG_SIGNATURE.size && PNG_SIGNATURE.indices.all { this[it] == PNG_SIGNATURE[it] }

private val PNG_SIGNATURE = byteArrayOf(
    0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
)

/**
 * The chosen format; null is Automatic, the default: a [png] source stays lossless PNG, every other one becomes JPEG.
 * JPEG, chosen or automatic, gives way to PNG for a [transparent] picture (an AI cut-out, WebP, AVIF, HEIC), as it
 * would turn its clear parts black.
 */
internal fun ImageExportFormat?.forPicture(transparent: Boolean, png: Boolean): ImageExportFormat {
    val format = this ?: if (png) ImageExportFormat.PNG else ImageExportFormat.JPEG
    return if (format == ImageExportFormat.JPEG && transparent) ImageExportFormat.PNG else format
}

/** Whether any pixel is not fully opaque; a bitmap without an alpha channel is not read. */
internal fun Bitmap.hasTransparentPixel(): Boolean {
    if (!hasAlpha()) return false
    val row = IntArray(width)
    for (y in 0 until height) {
        getPixels(row, 0, width, 0, y, width, 1)
        if (row.any { it ushr 24 != 0xff }) return true
    }
    return false
}
