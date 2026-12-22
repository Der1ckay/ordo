/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.gallery

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import me.zhanghai.android.files.coil.RecipeThumbnailInfo

data class GalleryImage(
    val uri: String,
    val name: String,
    val mimeType: String,
    val dateTakenMillis: Long,
    val dateModifiedSeconds: Long,
    val bucketId: String = "",
    val bucketDisplayName: String = "",
    val relativePath: String = "",
    val volumeName: String = "",
    val thumbnailRecipe: RecipeThumbnailInfo? = null,
    /** The file behind the MediaStore entry when it is readable; the viewer then offers editing, delete and the rest. */
    val filePath: String? = null
) {
    val timestampMillis: Long
        get() = dateTakenMillis.takeIf { it > 0 } ?: dateModifiedSeconds * 1000
}

data class GalleryAlbumKey(
    val bucketId: String,
    val relativePath: String,
    val volumeName: String
)

data class GalleryAlbum(
    val key: GalleryAlbumKey,
    val name: String,
    val cover: GalleryImage,
    val images: List<GalleryImage>
)

sealed class GallerySectionKey {
    data object Today : GallerySectionKey()
    data object Yesterday : GallerySectionKey()
    data class Day(val date: LocalDate) : GallerySectionKey()
    data class Month(val month: YearMonth) : GallerySectionKey()
}

data class GallerySection(
    val key: GallerySectionKey,
    val month: YearMonth,
    val images: List<GalleryImage>
)

/** Groups a stable newest-first timeline in [zone]. Images older than [recentDayCount] share month sections. */
fun groupGalleryImages(
    images: List<GalleryImage>,
    today: LocalDate,
    zone: ZoneId,
    recentDayCount: Long = 30
): List<GallerySection> {
    val sorted = images.withIndex().sortedWith(
        compareByDescending<IndexedValue<GalleryImage>> { it.value.timestampMillis }
            .thenBy { it.index }
    ).map { it.value }
    val oldBefore = today.minusDays(recentDayCount)
    return sorted.groupByPreservingOrder { image ->
        val date = Instant.ofEpochMilli(image.timestampMillis).atZone(zone).toLocalDate()
        when {
            date == today -> GallerySectionKey.Today
            date == today.minusDays(1) -> GallerySectionKey.Yesterday
            date.isBefore(oldBefore) -> GallerySectionKey.Month(YearMonth.from(date))
            else -> GallerySectionKey.Day(date)
        }
    }.map { (key, sectionImages) ->
        val date = Instant.ofEpochMilli(sectionImages.first().timestampMillis).atZone(zone).toLocalDate()
        GallerySection(key, YearMonth.from(date), sectionImages)
    }
}

/** Groups images by their MediaStore folder and returns special folders before the newest remaining folders. */
fun groupGalleryAlbums(images: List<GalleryImage>): List<GalleryAlbum> =
    images.groupBy { image ->
        GalleryAlbumKey(image.bucketId, image.relativePath, image.volumeName)
    }.map { (key, albumImages) ->
        val sortedImages = albumImages.withIndex().sortedWith(
            compareByDescending<IndexedValue<GalleryImage>> { it.value.timestampMillis }
                .thenBy { it.index }
        ).map { it.value }
        val first = sortedImages.first()
        GalleryAlbum(
            key,
            first.bucketDisplayName.ifBlank {
                first.relativePath.trimEnd('/').substringAfterLast('/').ifBlank { first.name }
            },
            first,
            sortedImages
        )
    }.sortedWith(
        compareBy<GalleryAlbum> { albumPriority(it) }
            .thenByDescending { it.cover.timestampMillis }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
    )

private fun albumPriority(album: GalleryAlbum): Int {
    return when {
        album.name.equals("camera", ignoreCase = true) || album.name.equals("dcim", ignoreCase = true) -> 0
        album.name.equals("screenshots", ignoreCase = true) -> 1
        else -> 2
    }
}

private fun <T, K> List<T>.groupByPreservingOrder(key: (T) -> K): Map<K, List<T>> {
    val groups = linkedMapOf<K, MutableList<T>>()
    for (item in this) groups.getOrPut(key(item)) { mutableListOf() } += item
    return groups
}
