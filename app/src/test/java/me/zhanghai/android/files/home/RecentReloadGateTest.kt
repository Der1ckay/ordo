/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentReloadGateTest {
    private val gate = RecentReloadGate()

    @Test
    fun aJobThatEndsWhileWatchingIsReadImmediately() {
        gate.setWatching(true, hidden = false)
        assertTrue(gate.onJobFinished())
        val (changed, read) = gate.setWatching(true, hidden = false)
        assertFalse(changed)
        assertFalse(read)
    }

    @Test
    fun aJobThatEndsDuringRotationIsReadWhenWatchingResumes() {
        gate.setWatching(true, hidden = false)
        assertTrue(gate.setWatching(false, hidden = false).first)
        assertFalse(gate.onJobFinished())
        val (changed, read) = gate.setWatching(true, hidden = false)
        assertTrue(changed)
        assertTrue(read)
    }

    @Test
    fun aJobThatEndsWhileHiddenWaitsForTheResumeReload() {
        gate.setWatching(true, hidden = false)
        gate.setWatching(false, hidden = false)
        assertFalse(gate.onJobFinished())
        val (changed, read) = gate.setWatching(true, hidden = true)
        assertTrue(changed)
        assertFalse(read)
        gate.markReloaded()
        gate.setWatching(false, hidden = true)
        val (_, readAgain) = gate.setWatching(true, hidden = false)
        assertFalse(readAgain)
    }

    @Test
    fun aRequestedRefreshSurvivesAnotherStopUntilAFreshReadCompletes() {
        gate.setWatching(true, hidden = false)
        assertTrue(gate.onJobFinished())
        repeat(2) {
            gate.setWatching(false, hidden = false)
            assertTrue(gate.setWatching(true, hidden = false).second)
        }
        gate.markReloaded()
        gate.setWatching(false, hidden = false)
        assertFalse(gate.setWatching(true, hidden = false).second)
    }
}
