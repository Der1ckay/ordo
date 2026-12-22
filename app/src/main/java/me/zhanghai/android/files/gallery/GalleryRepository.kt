/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.gallery

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import java8.nio.file.Paths
import me.zhanghai.android.files.coil.readRecipeThumbnail

class GalleryRepository(private val context: Context) {
    fun load(): List<GalleryImage> {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val projection = buildList {
            add(MediaStore.Images.Media._ID)
            add(MediaStore.Images.Media.DISPLAY_NAME)
            add(MediaStore.Images.Media.MIME_TYPE)
            add(MediaStore.Images.Media.DATE_TAKEN)
            add(MediaStore.Images.Media.DATE_MODIFIED)
            add(MediaStore.Images.Media.BUCKET_ID)
            add(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            add(MediaStore.Images.Media.DATA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.RELATIVE_PATH)
                add(MediaStore.MediaColumns.VOLUME_NAME)
            }
        }.toTypedArray()
        val projectionWithoutData = projection.filterNot { it == MediaStore.Images.Media.DATA }.toTypedArray()
        val stableOrder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${MediaStore.MediaColumns.VOLUME_NAME} ASC, ${MediaStore.Images.Media._ID} DESC"
        } else {
            "${MediaStore.Images.Media._ID} DESC"
        }
        val cursor = try {
            context.contentResolver.query(collection, projection, null, null, stableOrder)
        } catch (_: IllegalArgumentException) {
            context.contentResolver.query(collection, projectionWithoutData, null, null, stableOrder)
        }
        val missingPaths = mutableListOf<String>()
        val missingIds = mutableListOf<Long>()
        val images = buildList {
            cursor?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val mimeColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
                val takenColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
                val modifiedColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
                val bucketIdColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID)
                val bucketNameColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val dataColumn = cursor.getColumnIndex(MediaStore.Images.Media.DATA)
                val relativePathColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
                } else {
                    -1
                }
                val volumeColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.VOLUME_NAME)
                } else {
                    -1
                }
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    val imageCollection = if (volumeColumn >= 0) {
                        cursor.getString(volumeColumn)?.let { MediaStore.Images.Media.getContentUri(it) }
                            ?: collection
                    } else {
                        collection
                    }
                    val data = if (dataColumn >= 0) cursor.getString(dataColumn) else null
                    val filePath = sharedStoragePath(data)
                    // MediaStore keeps rows of files moved to the trash or deleted by another app for a while: skip
                    // them like the home screen does, and ask for a rescan.
                    if (filePath == null && !data.isNullOrBlank() && !java.io.File(data).exists()) {
                        missingPaths += data
                        missingIds += id
                        continue
                    }
                    val thumbnailRecipe = filePath?.let {
                        runCatching { Paths.get(it) }.getOrNull()?.let(::readRecipeThumbnail)
                    }
                    add(
                        GalleryImage(
                            ContentUris.withAppendedId(imageCollection, id).toString(),
                            cursor.getString(nameColumn).orEmpty(),
                            cursor.getString(mimeColumn) ?: "image/*",
                            cursor.getLong(takenColumn),
                            cursor.getLong(modifiedColumn),
                            cursor.getString(bucketIdColumn).orEmpty(),
                            cursor.getString(bucketNameColumn).orEmpty(),
                            if (relativePathColumn >= 0) cursor.getString(relativePathColumn).orEmpty() else "",
                            if (volumeColumn >= 0) cursor.getString(volumeColumn).orEmpty() else "",
                            thumbnailRecipe,
                            filePath
                        )
                    )
                }
            }
        }
        if (missingPaths.isNotEmpty()) me.zhanghai.android.files.home.StaleMedia.forget(missingPaths, missingIds)
        return images
    }
}

/**
 * The MediaStore DATA column is written by other apps on older Android versions and may point anywhere, also into
 * Ordo's own private storage. Only a canonical, readable regular file in shared storage is used; anything else keeps
 * the content URI.
 */
internal fun sharedStoragePath(data: String?): String? {
    if (data.isNullOrBlank()) return null
    val file = runCatching { java.io.File(data).canonicalFile }.getOrNull() ?: return null
    if (!isSharedStoragePath(file.path)) return null
    return file.path.takeIf { file.isFile && file.canRead() }
}

// Shared storage is case-insensitive (FUSE), so "/ANDROID/DATA/" reaches the same app folders: compare folded.
internal fun isSharedStoragePath(canonicalPath: String): Boolean {
    val folded = canonicalPath.lowercase(java.util.Locale.ROOT)
    return folded.startsWith("/storage/") && !folded.contains("/android/data/") && !folded.contains("/android/obb/")
}
