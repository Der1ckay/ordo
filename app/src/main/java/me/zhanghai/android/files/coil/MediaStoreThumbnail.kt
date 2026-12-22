/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.coil

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.CancellationSignal
import android.provider.MediaStore
import android.util.Size
import java8.nio.file.Path
import java8.nio.file.attribute.BasicFileAttributes

/**
 * The thumbnail Android keeps for a photo or video. Decoding a 12-megapixel JPEG for a list icon reads the whole file every
 * time it scrolls into view; Android's thumbnail is a small file, made once and kept on disk.
 *
 * Measured on an emulator (Android 16, 3 MB photos of 4080 x 3060): about 10 ms per photo instead of 35 to 55 ms once
 * Android has the thumbnail, about 80 ms the first time it has to make it. For 200 kB pictures decoding the file
 * (11 ms) is as fast as asking Android (8 to 19 ms), hence [MIN_SIZE].
 */
object MediaStoreThumbnail {
    // Photo formats only: Android's thumbnails are still JPEGs, so a PNG would lose its transparency and a GIF or
    // WebP its animation.
    private val MIME_TYPES = setOf("image/jpeg", "image/heic", "image/heif")

    private const val MIN_SIZE = 1024 * 1024L

    /**
     * Null when Android has no thumbnail to give or asking is not worth it (before Android 10, not a photo, a small
     * file, not indexed, or indexed before the file last changed): the caller then decodes the file itself, as before.
     */
    fun load(
        context: Context, path: Path, attributes: BasicFileAttributes, mimeType: String, width: Int, height: Int,
        signal: CancellationSignal
    ): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || mimeType !in MIME_TYPES ||
            attributes.size() < MIN_SIZE
        ) {
            return null
        }
        return loadIndexed(context, path, attributes, false, width, height, signal)
    }

    fun loadVideo(
        context: Context, path: Path, attributes: BasicFileAttributes, width: Int, height: Int,
        signal: CancellationSignal
    ): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return loadIndexed(context, path, attributes, true, width, height, signal)
    }

    private fun loadIndexed(
        context: Context, path: Path, attributes: BasicFileAttributes, video: Boolean, width: Int, height: Int,
        signal: CancellationSignal
    ): Bitmap? {
        return try {
            val resolver = context.contentResolver
            val uri = if (video) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            val id = resolver.query(
                uri, arrayOf(
                    MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.SIZE
                ),
                "${MediaStore.Images.Media.DATA} = ?", arrayOf(path.toString()), null, signal
            )?.use { cursor ->
                // An index older than the file would give the picture the file had before.
                if (cursor.moveToFirst() &&
                    cursor.getLong(1) == attributes.lastModifiedTime().toMillis() / 1000 &&
                    (!video || isCurrentVideoThumbnail(
                        cursor.getLong(2), cursor.getLong(1), attributes.size(), attributes.lastModifiedTime().toMillis()
                    ))
                ) {
                    cursor.getLong(0)
                } else {
                    null
                }
            } ?: return null
            resolver.loadThumbnail(ContentUris.withAppendedId(uri, id), Size(width, height), signal)
        } catch (e: Exception) {
            if (video) signal.throwIfCanceled()
            // No permission, file gone, a provider that fails: decode the file instead.
            null
        }
    }
}
