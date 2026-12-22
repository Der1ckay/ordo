/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.audio.lyrics

import java.io.ByteArrayOutputStream
import me.zhanghai.android.files.viewer.audio.lyrics.SemanticLyrics.SyncedLyrics
import me.zhanghai.android.files.viewer.audio.lyrics.SemanticLyrics.UnsyncedLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The LRC dialects beyond plain lines (speakers, durations, multi-line, bidi) and ID3 SYLT frames. */
class SemanticLyricsTest {
    private fun synced(lrc: String, multiLine: Boolean = false) =
        parseLrc(lrc, trimEnabled = true, multiLineEnabled = multiLine) as SyncedLyrics

    private fun SemanticLyrics.LyricLine.wordTexts() = words!!.map { text.substring(it.charRange) }

    @Test
    fun everyTimestampFormatIsRead() {
        val lines = synced("[00:11]A\n[00:12:22]B\n[00:13.222]C\n[00:14:222]D\n[01:00.5]E").text
        assertEquals(listOf(11_000uL, 12_220uL, 13_222uL, 14_222uL, 60_500uL), lines.map { it.start })
    }

    @Test
    fun windowsLineEndsSplitLines() {
        assertEquals(listOf("A", "B"), synced("[00:01.00]A\r\n[00:02.00]B\r\n").text.map { it.text })
        assertEquals(listOf("A", "B"), synced("[00:01.00]A\r[00:02.00]B").text.map { it.text })
    }

    @Test
    fun onlyZeroTimestampsAreReadAsPlainText() {
        val lyrics = parseLrc("[00:00.00]Eins\n[00:00.00]Zwei", trimEnabled = true, multiLineEnabled = false)
        assertTrue(lyrics is UnsyncedLyrics)
        assertEquals(listOf("Eins", "Zwei"), lyrics!!.unsyncedText.map { it.first })
    }

    @Test
    fun plainTextKeepsInnerBlankLinesButNotLeadingOnes() {
        val lyrics = parseLrc("\n\nA\n\nB", trimEnabled = true, multiLineEnabled = false) as UnsyncedLyrics
        assertEquals(listOf("A", "", "B"), lyrics.unsyncedText.map { it.first })
    }

    @Test
    fun aLineWithADurationEndsThere() {
        val lines = synced("[00:01.00-00:02.50]Eins\n[00:05.00]Zwei").text
        assertEquals(2_500uL, lines[0].end)
        assertFalse(lines[0].endIsImplicit)
        // The last line has nothing after it: it lasts to the end of the song.
        assertEquals(Long.MAX_VALUE.toULong(), lines[1].end)
    }

    @Test
    fun anUntimedLineEndsWhereTheNextBegins() {
        assertEquals(4_999uL, synced("[00:01.00]A\n[00:05.00]B").text[0].end)
    }

    @Test
    fun speakersOfADuet() {
        val lines = synced("[00:01.00]v1:Ich\n[00:02.00]v2:Du\n[00:03.00] v3:Wir").text
        assertEquals(listOf("Ich", "Du", "Wir"), lines.map { it.text })
        assertEquals(listOf(SpeakerEntity.Voice1, SpeakerEntity.Voice2, SpeakerEntity.Group), lines.map { it.speaker })
        assertTrue(lines[1].speaker!!.isVoice2)
        assertTrue(lines[0].speaker!!.isWidthLimited)
    }

    @Test
    fun aSingleVoiceIsNotWidthLimited() {
        // Without a second voice, v1: is the only singer: no width limit.
        val lines = synced("[00:01.00]v1:Ich\n[00:02.00]Weiter").text
        assertEquals(SpeakerEntity.Voice, lines[0].speaker)
        assertNull(lines[1].speaker)
    }

    @Test
    fun aBackgroundLineFollowsItsMainVoice() {
        val lrc = "[ti:Duett]\n[00:01.00]v2:Haupt\n[bg:<00:01.50>Echo <00:02.00>]\n[00:03.00]v1:Weiter"
        val lines = synced(lrc).text
        assertEquals(listOf("Haupt", "Echo", "Weiter"), lines.map { it.text })
        assertEquals(
            listOf(SpeakerEntity.Voice2, SpeakerEntity.Voice2Background, SpeakerEntity.Voice1),
            lines.map { it.speaker }
        )
        assertTrue(lines[1].speaker!!.isBackground)
        // The background line ends with its last word mark, the main line where the background begins.
        assertEquals(1_999uL, lines[1].end)
        assertEquals(1_499uL, lines[0].end)
    }

    @Test
    fun aBackgroundLineOnTheFirstLyricLineAlsoFollowsItsMainVoice() {
        // Without a header line before it, the main line's v2: was not found and the echo went to the other side.
        val lines = synced("[00:01.00]v2:Haupt\n[bg:<00:01.50>Echo <00:02.00>]\n[00:03.00]v1:Weiter").text
        assertEquals(SpeakerEntity.Voice2Background, lines[1].speaker)
        val group = synced("[00:01.00]v3:Alle[bg:<00:01.50>Echo <00:02.00>]\n[00:03.00]Weiter").text
        assertEquals(listOf("Alle", "Echo", "Weiter"), group.map { it.text })
        assertEquals(SpeakerEntity.GroupBackground, group[1].speaker)
    }

    @Test
    fun multiLineModeKeepsTheLinesBetweenTwoTimestamps() {
        val lrc = "[00:01.00]Erste\nFortsetzung\n[00:03.00]Zweite"
        assertEquals(listOf("Erste\nFortsetzung", "Zweite"), synced(lrc, multiLine = true).text.map { it.text })
        // Without it the untimed line is dropped.
        assertEquals(listOf("Erste", "Zweite"), synced(lrc).text.map { it.text })
    }

    @Test
    fun aRepeatedLineShiftsItsWordTimesToo() {
        val lines = synced("[00:01.00][00:05.00]<00:01.00>Re <00:01.50>frain <00:02.00>").text
        assertEquals(listOf(1_000uL, 5_000uL), lines.map { it.start })
        assertEquals(listOf(1_000uL, 1_500uL), lines[0].words!!.map { it.begin })
        assertEquals(listOf(5_000uL, 5_500uL), lines[1].words!!.map { it.begin })
        assertEquals(listOf(5_499uL, 5_999uL), lines[1].words!!.map { it.endInclusive })
        assertEquals(listOf("Re", "frain"), lines[1].wordTexts())
        // The copy has its own words: the bidi pass changing one must not change the other.
        assertFalse(lines[0].words === lines[1].words)
    }

    @Test
    fun wordsWithoutLineTimestamps() {
        val lines = synced("<00:01.00>Nur <00:01.80>Wörter\n<00:03.00>Zweite <00:03.60>Zeile <00:04.00>").text
        assertEquals(listOf("Nur Wörter", "Zweite Zeile"), lines.map { it.text })
        assertEquals(listOf(1_000uL, 3_000uL), lines.map { it.start })
        // The last word without its own end mark lasts until the next line.
        assertEquals(2_999uL, lines[0].words!![1].endInclusive)
        assertEquals(2_999uL, lines[0].end)
        assertEquals(3_999uL, lines[1].end)
        assertEquals(listOf("Zweite", "Zeile"), lines[1].wordTexts())
    }

    @Test
    fun theLastWordOfTheSongIsEstimatedFromTheOthers() {
        // "ab" takes 200 ms for 2 characters: "cdef" gets 100 ms per character.
        val line = synced("[00:01.00]<00:01.00>ab <00:01.20>cdef").text.single()
        assertEquals(1_600uL, line.words!!.last().endInclusive)
        assertEquals(1_600uL, line.end)
    }

    @Test
    fun bidirectionalBarriers() {
        assertEquals(emptyList<Pair<Int, Boolean>>(), findBidirectionalBarriers(""))
        assertEquals(listOf(-1 to true), findBidirectionalBarriers("שלום"))
        assertEquals(listOf(-1 to false, 4 to true, 9 to false), findBidirectionalBarriers("abc שלום def"))
        // No strong character at all: left to right.
        assertEquals(listOf(-1 to false), findBidirectionalBarriers("123 ..."))
    }

    @Test
    fun wordsGetTheirDirection() {
        val line = synced("[00:01.00]<00:01.00>שלום <00:01.50>world <00:02.00>").text.single()
        assertEquals(listOf(true, false), line.words!!.map { it.isRtl })
    }

    @Test
    fun aWordChangingDirectionIsSplitAtTheBarrier() {
        val line = synced("[00:01.00]<00:01.00>abcשלום<00:02.00>").text.single()
        val words = line.words!!
        assertEquals(listOf("abc", "שלום"), line.wordTexts())
        assertEquals(listOf(false, true), words.map { it.isRtl })
        // 1000 ms for 7 characters: the barrier after 3 characters lies at 428 ms.
        assertEquals(listOf(1_000uL, 1_428uL), words.map { it.begin })
        assertEquals(1_427uL, words[0].endInclusive)
        assertEquals(1_999uL, words[1].endInclusive)
    }

    private fun syltData(charset: java.nio.charset.Charset, terminator: Int, vararg entries: Pair<String, Int>) =
        ByteArrayOutputStream().apply {
            for ((text, time) in entries) {
                write(text.toByteArray(charset))
                repeat(terminator) { write(0) }
                write(byteArrayOf((time ushr 24).toByte(), (time ushr 16).toByte(), (time ushr 8).toByte(), time.toByte()))
            }
        }.toByteArray()

    @Test
    fun syltInUtf16WithMpegFrameTimes() {
        // 441 MPEG-1 frames at 44.1 kHz are 441 × 1152 samples: 11.52 s.
        val sylt = SyltLyrics.decode(1, 1, 44_100, syltData(Charsets.UTF_16, 2, "Ä" to 441, "\nB" to 882))!!
        assertEquals(listOf("Ä", "\nB"), sylt.text.map { it.text })
        assertEquals(listOf(11_520u, 23_040u), sylt.text.map { it.timestamp })
        val mpeg2 = SyltLyrics.decode(2, 1, 22_050, syltData(Charsets.UTF_16BE, 2, "x" to 100))!!
        assertEquals(2_612u, mpeg2.text.single().timestamp)
        assertEquals("ü", SyltLyrics.decode(0, 2, 0, syltData(Charsets.ISO_8859_1, 1, "ü" to 5))!!.text.single().text)
    }

    @Test
    fun syltWithAnUnknownTimeFormatOrSampleRateIsNull() {
        assertNull(SyltLyrics.decode(3, 1, 12_345, syltData(Charsets.UTF_8, 1, "A" to 1)))
        assertNull(SyltLyrics.decode(3, 7, 0, syltData(Charsets.UTF_8, 1, "A" to 1)))
    }

    @Test
    fun syltLineEndsAtItsTrailingBlankMark() {
        val sylt = SyltLyrics.decode(3, 2, 0, syltData(Charsets.UTF_8, 1, "Eins" to 1000, " " to 1800, "\nZwei" to 3000))!!
        val lines = sylt.toSyncedLyrics(trimEnabled = true).text
        assertEquals(listOf("Eins", "Zwei"), lines.map { it.text })
        assertEquals(1_799uL, lines[0].end)
        assertFalse(lines[0].endIsImplicit)
        assertEquals(Long.MAX_VALUE.toULong(), lines[1].end)
    }

    @Test
    fun syltWordsOfLaterLinesPointAtTheirOwnCharacters() {
        // The newline that starts a SYLT line is cut from its text: the words must move with it.
        val sylt = SyltLyrics.decode(
            3, 2, 0,
            syltData(Charsets.UTF_8, 1, "Hal" to 1000, "lo" to 1500, "\nZwei" to 3000, " Drei" to 3500, "\r\nVier" to 5000)
        )!!
        val lines = sylt.toSyncedLyrics(trimEnabled = true).text
        assertEquals(listOf("Hallo", "Zwei Drei", "Vier"), lines.map { it.text })
        assertEquals(listOf("Hal", "lo"), lines[0].wordTexts())
        assertEquals(listOf("Zwei", "Drei"), lines[1].wordTexts())
        assertEquals(listOf(3_000uL, 3_500uL), lines[1].words!!.map { it.begin })
        assertEquals(3_499uL, lines[1].words!![0].endInclusive)
        // The last word of a line lasts until the next line.
        assertEquals(4_999uL, lines[1].words!![1].endInclusive)
    }

    @Test
    fun syltLinesAtTheSameTimeAreTranslations() {
        val sylt = SyltLyrics.decode(3, 2, 0, syltData(Charsets.UTF_8, 1, "Hallo" to 1000, "\nHello" to 1000, "\nX" to 2000))!!
        val lines = sylt.toSyncedLyrics(trimEnabled = true).text
        assertEquals(listOf(false, true, false), lines.map { it.isTranslated })
        assertEquals(1_999uL, lines[1].end)
    }
}
