/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.gallery

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryQueryTest {
    private val today = LocalDate.of(2026, 12, 12)
    private val berlin = ZoneId.of("Europe/Berlin")

    @Test
    fun `parses full day and localized relative days`() {
        assertRange("10.12.2026", LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 10))
        assertRange("heute", today, today)
        assertRange("today", today, today)
        assertRange("gestern", today.minusDays(1), today.minusDays(1))
        assertRange("yesterday", today.minusDays(1), today.minusDays(1))
    }

    @Test
    fun `parses German and English month names with or without a year`() {
        assertRange("10. Dezember", LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 10))
        assertRange("10 December", LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 10))
        assertRange("10 December 2025", LocalDate.of(2025, 12, 10), LocalDate.of(2025, 12, 10))
        // Without a year, a day still ahead this year means last year.
        assertRange("24. Dezember", LocalDate.of(2025, 12, 24), LocalDate.of(2025, 12, 24))
        assertRange("März 2026", LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31))
        assertRange("March 2026", LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31))
    }

    @Test
    fun `parses numeric month year and range boundaries`() {
        assertRange("12/2026", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31))
        assertRange("2025", LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31))
        assertRange("1.12.–10.12.2026", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10))
        assertRange("31.12.2025–2.1.2026", LocalDate.of(2025, 12, 31), LocalDate.of(2026, 1, 2))
    }

    @Test
    fun `invalid date falls back to accent-insensitive name search`() {
        assertEquals(GalleryQuery.Name("31. februar"), parseGalleryQuery("31. Februar", today, berlin))
        val images = listOf(
            GalleryImage("1", "Grüße-am-See.jpg", "image/jpeg", 1, 0),
            GalleryImage("2", "Berge.jpg", "image/jpeg", 2, 0)
        )
        assertEquals(listOf("1"), filterGalleryImages(images, "GRUSSE", today, berlin).map { it.uri })
    }

    @Test
    fun `date boundaries use the injected time zone`() {
        val berlinRange = parseGalleryQuery("10.12.2026", today, berlin) as GalleryQuery.DateRange
        val losAngelesRange = parseGalleryQuery(
            "10.12.2026", today, ZoneId.of("America/Los_Angeles")
        ) as GalleryQuery.DateRange

        assertEquals(9 * 60 * 60 * 1000L, losAngelesRange.startMillis - berlinRange.startMillis)
        assertEquals(
            LocalDate.of(2026, 12, 11).atStartOfDay(berlin).toInstant().toEpochMilli(),
            berlinRange.endMillisExclusive
        )
    }

    private fun assertRange(input: String, start: LocalDate, endInclusive: LocalDate) {
        val query = parseGalleryQuery(input, today, berlin)
        assertTrue("Expected date query for $input but was $query", query is GalleryQuery.DateRange)
        query as GalleryQuery.DateRange
        assertEquals(start.atStartOfDay(berlin).toInstant().toEpochMilli(), query.startMillis)
        assertEquals(endInclusive.plusDays(1).atStartOfDay(berlin).toInstant().toEpochMilli(), query.endMillisExclusive)
    }
}
