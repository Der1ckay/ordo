/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.player

import me.zhanghai.android.files.player.LongFormPositionStore.Entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LongFormPositionStoreTest {
    private val hour = 3_600_000L

    @Test
    fun entriesRoundTripThroughTheirEncoding() {
        val entries = listOf(Entry("file:///Books/a%20b.mp3", 4_995_000, 18_131_000, 99), Entry("file:///c.m4b", 20_000, hour, 7))
        assertEquals(entries, LongFormPositionStore.decode(LongFormPositionStore.encode(entries)))
        assertTrue(LongFormPositionStore.decode("not json").isEmpty())
        assertTrue(LongFormPositionStore.decode(null).isEmpty())
    }

    @Test
    fun theOldestEntryGoesBeyondTheCap() {
        var entries = emptyList<Entry>()
        for (index in 1..5) {
            entries = LongFormPositionStore.update(entries, "file:///$index.mp3", 60_000, hour, index.toLong(), 3)
        }
        assertEquals(listOf("file:///5.mp3", "file:///4.mp3", "file:///3.mp3"), entries.map { it.pathUri })
        entries = LongFormPositionStore.update(entries, "file:///3.mp3", 90_000, hour, 9, 3)
        assertEquals(listOf(Entry("file:///3.mp3", 90_000, hour, 9)), entries.take(1))
        assertEquals(3, entries.size)
    }

    @Test
    fun theDefaultCapIs300() {
        var entries = emptyList<Entry>()
        for (index in 1..305) entries = LongFormPositionStore.update(entries, "f$index", 60_000, hour, index.toLong())
        assertEquals(300, entries.size)
        assertEquals("f6", entries.last().pathUri)
    }

    @Test
    fun anEntryAtFiveSecondsStaysButDoesNotResume() {
        val entries = LongFormPositionStore.update(emptyList(), "a", 5_000, hour, 1)
        assertEquals(listOf(Entry("a", 5_000, hour, 1)), entries)
        assertNull(LongFormPositionStore.resumeStart(entries.single(), 0))
    }

    @Test
    fun aFinishedEntryStaysAndDoesNotResume() {
        val entries = listOf(Entry("a", 60_000, hour, 1))
        // The last 15 seconds, 98 % and more; an automatic transition stores the duration itself.
        for (position in listOf(hour - 15_000, (hour * 0.98).toLong(), hour)) {
            val updated = LongFormPositionStore.update(entries, "a", position, hour, 2)
            assertEquals(Entry("a", position, hour, 2), updated.single())
            assertTrue(LongFormPositionStore.isFinished(position, hour))
            assertNull(LongFormPositionStore.resumeStart(updated.single(), 0))
        }
        assertFalse(LongFormPositionStore.isFinished(hour - 16_000 - hour / 50, hour))
        assertFalse(LongFormPositionStore.isFinished(5_000, 0))
    }

    @Test
    fun anAutomaticTransitionStoresTheOldFileAsFinished() {
        val entries = LongFormPositionStore.update(emptyList(), "a", 40 * 60_000, hour, 1)
        val updated = LongFormPositionStore.update(entries, "a", hour, hour, 2)
        assertEquals(1, updated.size)
        assertTrue(LongFormPositionStore.isFinished(updated.single().positionMs, updated.single().durationMs))
    }

    @Test
    fun anUnknownDurationKeepsThePreviousKnownDuration() {
        val entries = listOf(Entry("a", 60_000, hour, 1))
        assertEquals(Entry("a", 90_000, hour, 2),
            LongFormPositionStore.update(entries, "a", 90_000, 0, 2).single())
    }

    @Test
    fun leavingAnItemIncludesReplacementAtTheSameIndex() {
        assertTrue(LongFormPositionStore.leftMediaItem("old", "new", 0, 0))
        assertTrue(LongFormPositionStore.leftMediaItem("old", "old", 0, 1))
        assertFalse(LongFormPositionStore.leftMediaItem("old", "old", 0, 0))
    }

    @Test
    fun pendingMarkedLookupUsesOnlyTheLatestPositionAndCanBeCleared() {
        val pending = PendingLongFormPositions()
        pending.put("a", 0, 0)
        pending.put("a", 90_000, hour)
        assertEquals(PendingLongFormPositions.Position(90_000, hour), pending.take("a"))
        assertNull(pending.take("a"))
        pending.put("a", 120_000, hour)
        pending.remove("a")
        assertNull(pending.take("a"))
    }

    @Test
    fun longFormIsMarkedByAndroidOrTwentyMinutes() {
        assertTrue(LongFormPositionStore.isLongForm(true, 3 * 60_000))
        assertTrue(LongFormPositionStore.isLongForm(false, 20 * 60_000))
        assertFalse(LongFormPositionStore.isLongForm(false, 20 * 60_000 - 1))
        assertFalse(LongFormPositionStore.isLongForm(false, 0))
    }

    @Test
    fun resumeOnlyFromTheBeginningAndOnlyBeyondTenSeconds() {
        val entry = Entry("a", 5_000_000, 10_000_000, 1)
        assertEquals(5_000_000L, LongFormPositionStore.resumeStart(entry, 0))
        // TIME_UNSET is a negative number.
        assertEquals(5_000_000L, LongFormPositionStore.resumeStart(entry, Long.MIN_VALUE + 1))
        assertNull(LongFormPositionStore.resumeStart(entry, 1))
        assertEquals(5_000_000L, LongFormPositionStore.resumeStart(entry, 300, slackMs = 1_000))
        assertNull(LongFormPositionStore.resumeStart(entry, 30_000, slackMs = 1_000))
        assertNull(LongFormPositionStore.resumeStart(null, 0))
        assertNull(LongFormPositionStore.resumeStart(entry.copy(positionMs = 10_000), 0))
        assertNull(LongFormPositionStore.resumeStart(entry.copy(positionMs = 9_900_000), 0))
    }

    @Test
    fun aBookStartsAtTheFileSavedLast() {
        val paths = listOf("/b/1.mp3", "/b/2.mp3", "/b/3.mp3")
        val entries = mapOf(
            "/b/1.mp3" to Entry("file:///b/1.mp3", 60_000, hour, 5),
            "/b/2.mp3" to Entry("file:///b/2.mp3", 90_000, hour, 9),
            "/other.mp3" to Entry("file:///other.mp3", 90_000, hour, 99)
        )
        assertEquals(1, LongFormPositionStore.bookStartIndex(paths, entries))
        assertEquals(0, LongFormPositionStore.bookStartIndex(paths, emptyMap()))
    }

    @Test
    fun aFinishedFileStartsTheNextOneOrTheFirstWhenItWasTheLast() {
        val paths = listOf("/b/1.mp3", "/b/2.mp3", "/b/3.mp3")
        val finished = { savedMs: Long, name: String -> Entry("file://$name", hour, hour, savedMs) }
        assertEquals(1, LongFormPositionStore.bookStartIndex(paths, mapOf("/b/1.mp3" to finished(9, "/b/1.mp3"))))
        assertEquals(0, LongFormPositionStore.bookStartIndex(paths, mapOf(
            "/b/1.mp3" to Entry("file:///b/1.mp3", 60_000, hour, 1), "/b/3.mp3" to finished(9, "/b/3.mp3")
        )))
    }

    @Test
    fun aBookNeedsMostFilesLongForm() {
        val hourLong = false to hour
        val song = false to 4 * 60_000L
        assertTrue(LongFormPositionStore.isMostlyLongForm(listOf(hourLong, hourLong, song)))
        assertTrue(LongFormPositionStore.isMostlyLongForm(listOf(true to 60_000L)))
        assertFalse(LongFormPositionStore.isMostlyLongForm(listOf(hourLong, song)))
        assertFalse(LongFormPositionStore.isMostlyLongForm(listOf(song, song, hourLong)))
        assertFalse(LongFormPositionStore.isMostlyLongForm(emptyList()))
    }

    @Test
    fun clockAndNoticeAge() {
        assertEquals("1:23:45", LongFormPositionStore.clock(5_025_000))
        assertEquals("5:02", LongFormPositionStore.clock(302_000))
        assertTrue(LongFormPositionStore.shouldAnnounce("a", "a", 1_000, 0, 5_000))
        assertFalse(LongFormPositionStore.shouldAnnounce("a", "b", 1_000, 0, 5_000))
        assertFalse(LongFormPositionStore.shouldAnnounce("a", "a", 1_000, 1_000, 5_000))
        assertFalse(LongFormPositionStore.shouldAnnounce("a", "a", 1_000, 0, 20_000))
        assertFalse(LongFormPositionStore.shouldAnnounce("a", "a", 0, 0, 5_000))
    }

    @Test
    fun aNoticeThatArrivedBeforeItsItemIsAnnouncedWhenTheItemIsCurrent() {
        // The extras reach the controller while it still shows the old item (device walk-through, 6.12.2026).
        assertFalse(LongFormPositionStore.shouldAnnounce("book", "song", 1_000, 0, 1_100))
        assertTrue(LongFormPositionStore.shouldAnnounce("book", "book", 1_000, 0, 1_300))
    }

    @Test
    fun aPendingResumeIsPublishedOnlyOnceItsItemIsCurrent() {
        assertFalse(LongFormPositionStore.shouldPublishResume("book", "song", 0))
        assertTrue(LongFormPositionStore.shouldPublishResume("book", "book", 0))
        assertFalse(LongFormPositionStore.shouldPublishResume("book", "book", 1_000))
        assertFalse(LongFormPositionStore.shouldPublishResume(null, "book", 0))
    }
}
