/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.valueCompat

enum class ImageExportSize(val maxEdge: Int?) {
    ORIGINAL(null), EDGE_4096(4096), EDGE_2048(2048), EDGE_1080(1080)
}

data class ImageExportOptions(
    /** null: Automatic, see [forPicture]. */
    val format: ImageExportFormat? = null,
    val size: ImageExportSize = ImageExportSize.ORIGINAL,
    /** Location and camera details leave the copy; date, author and description stay. */
    val stripMetadata: Boolean = true
)

object ImageExportOptionsStore {
    fun read(): ImageExportOptions = decodeImageExportOptions(
        Settings.IMAGE_EXPORT_FORMAT.valueCompat,
        Settings.IMAGE_EXPORT_SIZE.valueCompat,
        Settings.IMAGE_EXPORT_STRIP_METADATA.valueCompat
    )

    fun write(options: ImageExportOptions) {
        Settings.IMAGE_EXPORT_FORMAT.putValue(options.format?.name ?: AUTOMATIC)
        Settings.IMAGE_EXPORT_SIZE.putValue(options.size.name)
        Settings.IMAGE_EXPORT_STRIP_METADATA.putValue(options.stripMetadata)
    }
}

private const val AUTOMATIC = "AUTO"

internal fun decodeImageExportOptions(format: String, size: String, stripMetadata: Boolean) = ImageExportOptions(
    enumValues<ImageExportFormat>().firstOrNull { it.name == format },
    enumValues<ImageExportSize>().firstOrNull { it.name == size } ?: ImageExportSize.ORIGINAL,
    stripMetadata
)

/** [size] with its long edge brought down to [maxEdge], or null when it already fits: never upscaled. */
internal fun exportSizeFor(size: ImageSize, maxEdge: Int?): ImageSize? {
    val longEdge = maxOf(size.width, size.height)
    if (maxEdge == null || longEdge <= maxEdge) return null
    fun scaled(edge: Int) = if (edge == longEdge) maxEdge else maxOf(1, ((edge.toLong() * maxEdge + longEdge / 2) / longEdge).toInt())
    return ImageSize(scaled(size.width), scaled(size.height))
}
