/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.gallery

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

class GalleryGroupingTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val today = LocalDate.of(2026, 12, 12)

    @Test
    fun `today yesterday and recent days get day sections`() {
        val sections = groupGalleryImages(
            listOf(
                image("today", at(2026, 12, 12, 8, 0)),
                image("yesterday", at(2026, 12, 11, 23, 59)),
                image("weekday", at(2026, 12, 5, 12, 0))
            ),
            today,
            zone
        )
        assertEquals(
            listOf(
                GallerySectionKey.Today,
                GallerySectionKey.Yesterday,
                GallerySectionKey.Day(LocalDate.of(2026, 12, 5))
            ),
            sections.map { it.key }
        )
    }

    @Test
    fun `month grouping starts only after thirty day boundary`() {
        val sections = groupGalleryImages(
            listOf(
                image("boundary", at(2026, 11, 12, 12, 0)),
                image("old-a", at(2026, 11, 11, 12, 0)),
                image("old-b", at(2026, 11, 1, 12, 0)),
                image("older-month", at(2026, 10, 31, 12, 0))
            ),
            today,
            zone
        )
        assertEquals(
            listOf(
                GallerySectionKey.Day(LocalDate.of(2026, 11, 12)),
                GallerySectionKey.Month(YearMonth.of(2026, 11)),
                GallerySectionKey.Month(YearMonth.of(2026, 10))
            ),
            sections.map { it.key }
        )
        assertEquals(listOf("old-a", "old-b"), sections[1].images.map { it.name })
    }

    @Test
    fun `device time zone controls the calendar day`() {
        val timestamp = LocalDateTime.of(2026, 12, 12, 0, 30)
            .atZone(ZoneId.of("Europe/Berlin")).toInstant().toEpochMilli()
        val image = image("near-midnight", timestamp)
        assertEquals(
            GallerySectionKey.Today,
            groupGalleryImages(listOf(image), today, ZoneId.of("Europe/Berlin")).single().key
        )
        assertEquals(
            GallerySectionKey.Yesterday,
            groupGalleryImages(listOf(image), today, ZoneId.of("America/Los_Angeles")).single().key
        )
    }

    @Test
    fun `zero date taken falls back to date modified seconds`() {
        val modified = at(2026, 12, 11, 10, 30) / 1000
        val image = GalleryImage("fallback", "fallback", "image/jpeg", 0, modified)
        val section = groupGalleryImages(listOf(image), today, zone).single()
        assertEquals(GallerySectionKey.Yesterday, section.key)
        assertEquals(modified * 1000, section.images.single().timestampMillis)
    }

    @Test
    fun `newest first ordering is stable for equal timestamps`() {
        val same = at(2026, 12, 12, 12, 0)
        val sections = groupGalleryImages(
            listOf(image("first", same), image("older", same - 1), image("second", same)),
            today,
            zone
        )
        assertEquals(listOf("first", "second", "older"), sections.single().images.map { it.name })
    }

    @Test
    fun `same-named folders on different paths stay separate`() {
        val albums = groupGalleryAlbums(
            listOf(
                albumImage("one", "7", "Holiday", "Pictures/2025/Holiday/", 2),
                albumImage("two", "7", "Holiday", "Pictures/2026/Holiday/", 3),
                albumImage("three", "7", "Holiday", "Pictures/2025/Holiday/", 1)
            )
        )

        assertEquals(2, albums.size)
        assertEquals(
            listOf("Pictures/2026/Holiday/", "Pictures/2025/Holiday/"),
            albums.map { it.key.relativePath }
        )
        assertEquals(listOf("one", "three"), albums[1].images.map { it.name })
    }

    @Test
    fun `camera then screenshots then remaining albums sorted by newest cover`() {
        val albums = groupGalleryAlbums(
            listOf(
                albumImage("trip", "1", "Trip", "Pictures/Trip/", 50),
                albumImage("shot", "2", "Screenshots", "Pictures/Screenshots/", 10),
                albumImage("camera", "3", "Camera", "DCIM/Camera/", 5),
                albumImage("family", "4", "Family", "Pictures/Family/", 40),
                albumImage("dcim", "5", "DCIM", "DCIM/", 3)
            )
        )

        assertEquals(listOf("Camera", "DCIM", "Screenshots", "Trip", "Family"), albums.map { it.name })
        assertEquals("trip", albums[3].cover.name)
    }

    private fun image(name: String, timestamp: Long) =
        GalleryImage(name, name, "image/jpeg", timestamp, 0)

    private fun albumImage(
        name: String,
        bucketId: String,
        bucketName: String,
        path: String,
        timestamp: Long
    ) = GalleryImage(
        name, name, "image/jpeg", timestamp, 0, bucketId, bucketName, path, "external_primary"
    )

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun onlySharedStoragePathsAreTrustedFromMediaStore() {
        org.junit.Assert.assertTrue(isSharedStoragePath("/storage/emulated/0/DCIM/Camera/a.jpg"))
        org.junit.Assert.assertTrue(isSharedStoragePath("/storage/1234-ABCD/Pictures/b.png"))
        org.junit.Assert.assertFalse(isSharedStoragePath("/data/data/com.beko2210.ordo/files/secret.jpg"))
        org.junit.Assert.assertFalse(isSharedStoragePath("/data/user/0/com.beko2210.ordo/cache/x.jpg"))
        org.junit.Assert.assertFalse(isSharedStoragePath("/storage/emulated/0/Android/data/com.beko2210.ordo/files/y.jpg"))
        org.junit.Assert.assertFalse(isSharedStoragePath("/sdcard/../data/data/x.jpg"))
        org.junit.Assert.assertFalse(isSharedStoragePath("/storage/emulated/0/ANDROID/Data/com.beko2210.ordo/files/z.jpg"))
    }
}
