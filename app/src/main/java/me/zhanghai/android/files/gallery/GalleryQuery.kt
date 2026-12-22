/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.gallery

import java.text.Normalizer
import java.time.DateTimeException
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

sealed class GalleryQuery {
    data class Name(val text: String) : GalleryQuery()
    data class DateRange(val startMillis: Long, val endMillisExclusive: Long) : GalleryQuery()
}

/** Parses gallery date syntax without Android APIs; unrecognized input deliberately becomes a name query. */
fun parseGalleryQuery(
    input: String,
    today: LocalDate,
    zone: ZoneId
): GalleryQuery {
    val text = normalizeGalleryText(input.trim())
    if (text == "heute" || text == "today") return dateQuery(today, today, zone)
    if (text == "gestern" || text == "yesterday") {
        val yesterday = today.minusDays(1)
        return dateQuery(yesterday, yesterday, zone)
    }
    return try {
        parseDateRange(text, zone)
            ?: parseSingleDate(text, today, zone)
            ?: parseMonth(text, zone)
            ?: parseYear(text, zone)
            ?: GalleryQuery.Name(normalizeGalleryText(input))
    } catch (_: DateTimeException) {
        GalleryQuery.Name(normalizeGalleryText(input))
    } catch (_: NumberFormatException) {
        GalleryQuery.Name(normalizeGalleryText(input))
    }
}

fun filterGalleryImages(
    images: List<GalleryImage>,
    input: String,
    today: LocalDate,
    zone: ZoneId
): List<GalleryImage> {
    if (input.isBlank()) return images
    return when (val query = parseGalleryQuery(input, today, zone)) {
        is GalleryQuery.Name -> images.filter { normalizeGalleryText(it.name).contains(query.text) }
        is GalleryQuery.DateRange -> images.filter {
            it.timestampMillis >= query.startMillis && it.timestampMillis < query.endMillisExclusive
        }
    }
}

private fun parseDateRange(text: String, zone: ZoneId): GalleryQuery.DateRange? {
    val match = RANGE.matchEntire(text) ?: return null
    val endYear = match.groupValues[6].toInt()
    val startYear = match.groupValues[3].takeIf { it.isNotEmpty() }?.toInt() ?: endYear
    val start = LocalDate.of(startYear, match.groupValues[2].toInt(), match.groupValues[1].toInt())
    val end = LocalDate.of(endYear, match.groupValues[5].toInt(), match.groupValues[4].toInt())
    if (end.isBefore(start)) return null
    return dateQuery(start, end, zone)
}

private fun parseSingleDate(text: String, today: LocalDate, zone: ZoneId): GalleryQuery.DateRange? {
    FULL_DATE.matchEntire(text)?.let { match ->
        val date = LocalDate.of(
            match.groupValues[3].toInt(), match.groupValues[2].toInt(), match.groupValues[1].toInt()
        )
        return dateQuery(date, date, zone)
    }
    DAY_AND_MONTH.matchEntire(text)?.let { match ->
        val month = monthNumber(match.groupValues[2]) ?: return null
        val year = match.groupValues[3].takeIf { it.isNotEmpty() }?.toInt() ?: today.year
        val day = LocalDate.of(year, month, match.groupValues[1].toInt())
        // Without a year the last such day is meant: "24. Dezember" on 5 January is last December.
        val date = if (match.groupValues[3].isEmpty() && day.isAfter(today)) day.minusYears(1) else day
        return dateQuery(date, date, zone)
    }
    return null
}

private fun parseMonth(text: String, zone: ZoneId): GalleryQuery.DateRange? {
    NUMERIC_MONTH.matchEntire(text)?.let { match ->
        val start = LocalDate.of(match.groupValues[2].toInt(), match.groupValues[1].toInt(), 1)
        return dateQuery(start, start.plusMonths(1).minusDays(1), zone)
    }
    WORD_MONTH.matchEntire(text)?.let { match ->
        val month = monthNumber(match.groupValues[1]) ?: return null
        val start = LocalDate.of(match.groupValues[2].toInt(), month, 1)
        return dateQuery(start, start.plusMonths(1).minusDays(1), zone)
    }
    return null
}

private fun parseYear(text: String, zone: ZoneId): GalleryQuery.DateRange? {
    if (!YEAR.matches(text)) return null
    val start = LocalDate.of(text.toInt(), 1, 1)
    return dateQuery(start, start.plusYears(1).minusDays(1), zone)
}

private fun dateQuery(start: LocalDate, endInclusive: LocalDate, zone: ZoneId) = GalleryQuery.DateRange(
    start.atStartOfDay(zone).toInstant().toEpochMilli(),
    endInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
)

private fun monthNumber(text: String): Int? = MONTHS[text]

internal fun normalizeGalleryText(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
    .replace(COMBINING_MARKS, "")
    .lowercase(Locale.ROOT)
    .replace("ß", "ss")
    .trim()

private val COMBINING_MARKS = Regex("\\p{M}+")
private val FULL_DATE = Regex("(\\d{1,2})\\.(\\d{1,2})\\.(\\d{4})")
private val NUMERIC_MONTH = Regex("(\\d{1,2})/(\\d{4})")
private val YEAR = Regex("\\d{4}")
private val RANGE = Regex(
    "(\\d{1,2})\\.(\\d{1,2})\\.(?:(\\d{4}))?\\s*[\\-–—]\\s*" +
        "(\\d{1,2})\\.(\\d{1,2})\\.(\\d{4})"
)
private val DAY_AND_MONTH = Regex("(\\d{1,2})\\.?\\s+([a-z]+)(?:\\s+(\\d{4}))?")
private val WORD_MONTH = Regex("([a-z]+)\\s+(\\d{4})")
private val MONTHS = mapOf(
    "januar" to 1, "january" to 1,
    "februar" to 2, "february" to 2,
    "marz" to 3, "march" to 3,
    "april" to 4,
    "mai" to 5, "may" to 5,
    "juni" to 6, "june" to 6,
    "juli" to 7, "july" to 7,
    "august" to 8,
    "september" to 9,
    "oktober" to 10, "october" to 10,
    "november" to 11,
    "dezember" to 12, "december" to 12
)
