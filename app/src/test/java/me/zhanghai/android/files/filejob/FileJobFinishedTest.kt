/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileJobFinishedTest {
    @Test
    fun claimCleanup_isOnce() {
        val job = object : FileJob() {
            override fun run() {}
        }
        assertTrue(job.claimCleanup())
        assertFalse(job.claimCleanup())
    }

    @Test
    fun notifyFinished_runsTheListenerOnce() {
        var runs = 0
        val job = object : FileJob() {
            override fun run() {}
        }
        job.onFinished = { runs++ }
        job.notifyFinished()
        job.notifyFinished()
        assertEquals(1, runs)
    }
}
