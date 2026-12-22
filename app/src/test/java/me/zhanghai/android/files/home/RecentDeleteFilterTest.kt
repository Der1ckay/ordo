/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

import java8.nio.file.Paths
import me.zhanghai.android.files.player.installTestFileSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentDeleteFilterTest {
    init {
        installTestFileSystem()
    }

    private fun path(name: String) = Paths.get("/storage/emulated/0/$name")

    private val a = path("a.txt")
    private val b = path("b.txt")
    private val c = path("c.txt")
    private val filter = RecentDeleteFilter<java8.nio.file.Path> { it }

    @Test
    fun confirmedDeleteLeavesAtOnceAndStaysGoneUntilTheNextRead() {
        assertEquals(listOf(a, b), filter.onLoaded(listOf(a, b), emptySet()))
        assertEquals(listOf(b), filter.onPending(setOf(a)))
        // The job ending must not put the card back: the list on disk has not been read yet.
        assertEquals(listOf(b), filter.onFinished(emptySet()))
        assertEquals(listOf(b), filter.onLoaded(listOf(b), emptySet()))
    }

    @Test
    fun failedOrCancelledDeleteComesBackOnTheNextRead() {
        filter.onLoaded(listOf(a, b), emptySet())
        filter.onPending(setOf(a))
        filter.onFinished(emptySet())
        assertEquals(listOf(a, b), filter.onLoaded(listOf(a, b), emptySet()))
    }

    @Test
    fun restoreAfterTrashShowsTheFileAgain() {
        filter.onLoaded(listOf(a, b), emptySet())
        filter.onPending(setOf(a))
        filter.onFinished(emptySet())
        assertEquals(listOf(b), filter.onLoaded(listOf(b), emptySet()))
        assertEquals(listOf(a, b), filter.onLoaded(listOf(a, b), emptySet()))
    }

    @Test
    fun aReloadWhileTheJobRunsKeepsTheFileHidden() {
        filter.onLoaded(listOf(a, b, c), emptySet())
        filter.onPending(setOf(a))
        assertEquals(listOf(b, c), filter.onLoaded(listOf(a, b, c), setOf(a)))
    }

    @Test
    fun aPathStaysOutWhileAnotherJobStillHoldsIt() {
        filter.onLoaded(listOf(a, b, c), emptySet())
        filter.onPending(setOf(a, b))
        assertEquals(listOf(c), filter.onFinished(setOf(b)))
        assertEquals(listOf(a, c), filter.onLoaded(listOf(a, b, c), setOf(b)))
    }

    @Test
    fun aReadThatStartedBeforeTheJobEndedCannotBringTheFileBack() {
        filter.onLoaded(listOf(a, b), emptySet())
        filter.onPending(setOf(a))
        val started = filter.generation
        filter.onFinished(emptySet())
        filter.noteJobFinished()
        assertNull(filter.onLoaded(listOf(a, b), emptySet(), started))
        // The stale read did not clear the hold.
        assertEquals(listOf(b), filter.onPending(emptySet()))
        assertEquals(listOf(a, b), filter.onLoaded(listOf(a, b), emptySet(), filter.generation))
    }

    @Test
    fun aLaterJobReadsTheFileBackAfterTheDeleteHadHeldIt() {
        val gate = RecentReloadGate()
        assertTrue(gate.setWatching(true, hidden = false).first)
        filter.onLoaded(listOf(a, b), emptySet())
        filter.onPending(setOf(a))
        filter.onFinished(emptySet())
        filter.noteJobFinished()
        assertTrue(gate.onJobFinished())
        assertEquals(listOf(b), filter.onLoaded(listOf(b), emptySet(), filter.generation))
        // Restore is not a delete: nothing new is held, but the job ending reads the disk again.
        filter.noteJobFinished()
        assertTrue(gate.onJobFinished())
        assertEquals(listOf(a, b), filter.onLoaded(listOf(a, b), emptySet(), filter.generation))
    }

    @Test
    fun aJobThatEndsDuringRotationIsReadWhenWatchingResumes() {
        val gate = RecentReloadGate()
        gate.setWatching(true, hidden = false)
        filter.onLoaded(listOf(a, b), emptySet())
        filter.onPending(setOf(a))
        assertTrue(gate.setWatching(false, hidden = false).first)
        val started = filter.generation
        filter.onFinished(emptySet())
        filter.noteJobFinished()
        assertFalse(gate.onJobFinished())
        assertNull(filter.onLoaded(listOf(a, b), emptySet(), started))
        val (changed, read) = gate.setWatching(true, hidden = false)
        assertTrue(changed)
        assertTrue(read)
        assertEquals(listOf(a, b), filter.onLoaded(listOf(a, b), emptySet(), filter.generation))
    }
}
