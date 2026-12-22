/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Drives the real AutoReload on virtual time: loads take [loadMs], counts started and finished loads. */
@OptIn(ExperimentalCoroutinesApi::class)
class AutoReloadTest {
    private class Loads(scope: TestScope, loadMs: Long) {
        var started = 0
        var finished = 0
        var active = 0
        var maxActive = 0
        val starts = mutableListOf<Long>()
        val ends = mutableListOf<Long>()
        val auto = AutoReload(scope, 800, 3000, 3000, { scope.testScheduler.currentTime }) {
            started++
            active++
            maxActive = maxOf(maxActive, active)
            starts += scope.testScheduler.currentTime
            // Synchronous repository scans keep working even if their coroutine is cancelled.
            withContext(NonCancellable) { delay(loadMs) }
            active--
            finished++
            ends += scope.testScheduler.currentTime
        }
    }

    /** Sends a signal every [everyMs] for [count] signals, starting now. */
    private fun TestScope.signals(auto: AutoReload, count: Int, everyMs: Long) = launch {
        repeat(count) { auto.signal(); delay(everyMs) }
    }

    @Test
    fun fiftyFilesInOneSecondLoadOnce() = runTest {
        val loads = Loads(this, 500)
        signals(loads.auto, 50, 20)
        advanceUntilIdle()
        assertEquals(1, loads.started)
        assertEquals(1, loads.finished)
    }

    @Test
    fun aLongCopyNeverCancelsASlowLoad() = runTest {
        // 20 s of changes every 100 ms, a load takes 5 s (a large library): every load that starts finishes.
        val loads = Loads(this, 5000)
        signals(loads.auto, 200, 100)
        advanceUntilIdle()
        assertEquals(loads.started, loads.finished)
        // Loads at 3, 11 and 19 s (5 s load + 3 s pause), plus one for the changes during the last load.
        assertEquals(listOf(3000L, 11000L, 19000L, 27000L), loads.starts)
    }

    @Test
    fun aLongCopyWithFastLoadsReloadsEveryThreeSeconds() = runTest {
        val loads = Loads(this, 100)
        signals(loads.auto, 100, 100)
        advanceUntilIdle()
        assertEquals(4, loads.started)
        assertEquals(4, loads.finished)
    }

    @Test
    fun aLongCopyLeavesThreeSecondsBetweenSlowLoads() = runTest {
        // 30 s of changes every 100 ms, a load takes 5 s: the disk gets a 3 s break after every automatic load.
        val loads = Loads(this, 5000)
        signals(loads.auto, 300, 100)
        advanceUntilIdle()
        for (i in 1 until loads.starts.size) {
            assertEquals(true, loads.starts[i] - loads.ends[i - 1] >= 3000)
        }
        assertEquals(loads.started, loads.finished)
    }

    @Test
    fun anExplicitReloadRightAfterAnAutomaticOneDoesNotWait() = runTest {
        val loads = Loads(this, 500)
        signals(loads.auto, 1, 0)
        advanceUntilIdle()
        val end = testScheduler.currentTime
        loads.auto.reloadNow()
        testScheduler.runCurrent()
        assertEquals(listOf(800L, end), loads.starts)
    }

    @Test
    fun stopDropsAReloadWaitingForItsPause() = runTest {
        // Changes during a load schedule one more after the pause; hiding the screen in that pause drops it.
        val loads = Loads(this, 2000)
        loads.auto.reloadNow()
        signals(loads.auto, 3, 100)
        testScheduler.advanceTimeBy(3000)
        loads.auto.stop()
        advanceUntilIdle()
        assertEquals(1, loads.started)
    }

    @Test
    fun aChangeStillWaitingWhenALoadEndsDoesNotStartASecondLoad() = runTest {
        // The first change marks the load dirty; the second is still in its quiet time when the load ends.
        val loads = Loads(this, 2000)
        loads.auto.reloadNow()
        launch { delay(100); loads.auto.signal(); delay(1400); loads.auto.signal() }
        advanceUntilIdle()
        assertEquals(2, loads.started)
        assertEquals(2, loads.finished)
    }

    @Test
    fun nothingStartsAfterStopAtTheEndOfACopy() = runTest {
        val loads = Loads(this, 2000)
        loads.auto.reloadNow()
        launch { delay(100); loads.auto.signal(); delay(1400); loads.auto.signal() }
        testScheduler.advanceTimeBy(2100)
        loads.auto.stop()
        advanceUntilIdle()
        assertEquals(1, loads.started)
    }

    @Test
    fun anExplicitReloadWaitsForTheRunningScan() = runTest {
        val loads = Loads(this, 1000)
        loads.auto.reloadNow()
        testScheduler.advanceTimeBy(500)
        loads.auto.reloadNow()
        advanceUntilIdle()
        assertEquals(2, loads.started)
        assertEquals(2, loads.finished)
        assertEquals(listOf(0L, 1000L), loads.starts)
        assertEquals(1, loads.maxActive)
    }

    @Test
    fun manyFinishedJobsDuringAScanCauseExactlyOneFollowingScan() = runTest {
        val loads = Loads(this, 5000)
        val gate = RecentReloadGate()
        gate.setWatching(true, hidden = false)
        loads.auto.reloadNow()
        testScheduler.advanceTimeBy(100)
        repeat(50) {
            if (gate.onJobFinished()) loads.auto.reloadNow()
            testScheduler.advanceTimeBy(90)
        }
        loads.auto.signal()
        advanceUntilIdle()
        assertEquals(listOf(0L, 5000L), loads.starts)
        assertEquals(2, loads.finished)
        assertEquals(1, loads.maxActive)
    }

    @Test
    fun stoppingDropsTheQueuedFinishRefreshUntilWatchingResumes() = runTest {
        val loads = Loads(this, 1000)
        val gate = RecentReloadGate()
        gate.setWatching(true, hidden = false)
        loads.auto.reloadNow()
        testScheduler.advanceTimeBy(100)
        if (gate.onJobFinished()) loads.auto.reloadNow()
        gate.setWatching(false, hidden = false)
        loads.auto.stop()
        advanceUntilIdle()
        assertEquals(1, loads.finished)
        val (_, read) = gate.setWatching(true, hidden = false)
        if (read) loads.auto.reloadNow()
        advanceUntilIdle()
        assertEquals(2, loads.finished)
        assertEquals(1, loads.maxActive)
    }

    @Test
    fun stopDropsPendingChanges() = runTest {
        val loads = Loads(this, 100)
        signals(loads.auto, 5, 20)
        testScheduler.advanceTimeBy(200)
        loads.auto.stop()
        advanceUntilIdle()
        // All five signals came in the first 80 ms; the hidden screen drops the reload they had scheduled.
        assertEquals(0, loads.started)
    }

    @Test
    fun changesDuringALoadRunItOnceMoreAfterwards() = runTest {
        val loads = Loads(this, 2000)
        loads.auto.reloadNow()
        signals(loads.auto, 3, 100)
        advanceUntilIdle()
        assertEquals(2, loads.started)
        assertEquals(2, loads.finished)
    }
}
