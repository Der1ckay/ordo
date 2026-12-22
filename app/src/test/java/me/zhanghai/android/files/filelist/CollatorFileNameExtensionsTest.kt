/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import java.text.Collator
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CollatorFileNameExtensionsTest {
    private val collator = Collator.getInstance(Locale.US).apply {
        strength = Collator.TERTIARY
    }

    @Test
    fun numericSegmentsSortByValueAndLeadingZerosBreakTies() {
        assertTrue(compare("file2.txt", "file10.txt") < 0)
        assertTrue(compare("file1.txt", "file01.txt") < 0)
        assertTrue(compare("file01.txt", "file001.txt") < 0)
        assertTrue(compare("chapter9part2", "chapter9part10") < 0)
    }

    @Test
    fun nonNumericSegmentsKeepLocaleCollationIncludingCaseAndAccents() {
        for ((left, right) in listOf("A" to "a", "cafe" to "café", "Å" to "B")) {
            assertEquals(
                collator.getCollationKey(left).compareTo(collator.getCollationKey(right)),
                compare(left, right)
            )
        }
        assertEquals(0, compare("Résumé.txt", "Résumé.txt"))
    }

    @Test
    fun emptyAndLongNamesProduceComparableKeys() {
        assertTrue(compare("", "a") < 0)
        val longName = "part" + "0".repeat(2_000) + "7"
        assertEquals(longName, collator.getCollationKeyForFileName(longName).sourceString)
        assertTrue(compare("part7", longName) < 0)
    }

    private fun compare(left: String, right: String): Int =
        collator.getCollationKeyForFileName(left)
            .compareTo(collator.getCollationKeyForFileName(right))
}
