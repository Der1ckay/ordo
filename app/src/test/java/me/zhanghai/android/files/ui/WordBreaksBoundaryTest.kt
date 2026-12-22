/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class WordBreaksBoundaryTest {
    @Test
    fun emptyTextAndOutOfRangeLineEndsAreIgnored() {
        assertEquals(emptyList<Int>(), WordBreaks.midWord("", intArrayOf(0, 1, -1)))
        assertEquals(emptyList<Int>(), WordBreaks.midWord("name", intArrayOf(-1, 0, 4, 5)))
    }

    @Test
    fun lettersAndDigitsAreWordCharactersButSeparatorsAreNot() {
        assertEquals(listOf(2), WordBreaks.midWord("ab3cd", intArrayOf(2)))
        assertEquals(emptyList<Int>(), WordBreaks.midWord("ab-3cd", intArrayOf(2, 3)))
        assertEquals(emptyList<Int>(), WordBreaks.midWord("ab.3cd", intArrayOf(2, 3)))
    }

    @Test
    fun breakableNameSupportsLongNamesAndKeepsCjkTextUntouched() {
        assertEquals(
            "01-\u200Bfirst-\u200Blight.\u200B2024-\u200BFINAL.\u200Bmp3",
            WordBreaks.breakableName("01-first-light.2024-FINAL.mp3")
        )
        assertEquals("", WordBreaks.breakableName(""))
        assertEquals("文件名-日本語", WordBreaks.breakableName("文件名-日本語").replace("\u200B", ""))

        val longName = "segment-".repeat(80) + "final.tar.gz"
        val breakableLongName = WordBreaks.breakableName(longName)
        assertEquals(longName, breakableLongName.replace("\u200B", ""))
        assertEquals(82, breakableLongName.count { it == '\u200B' })
    }

    @Test
    fun breaksBetweenCjkCharactersAreNotMidWord() {
        assertEquals(emptyList<Int>(), WordBreaks.midWord("漢かなカナ", intArrayOf(1, 2, 3)))
    }
}
