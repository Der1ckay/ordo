/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InterruptedIOException
import org.junit.Assert.*
import org.junit.Test

class InputStreamExtensionsTest {
    @Test fun copyToCopiesAllBytesAndReportsFinalProgress() {
        val bytes = ByteArray(20_000) { (it * 31).toByte() }
        val output = ByteArrayOutputStream()
        val progress = mutableListOf<Long>()
        ByteArrayInputStream(bytes).copyTo(output, 60_000) { progress += it }
        assertArrayEquals(bytes, output.toByteArray())
        assertEquals(listOf(bytes.size.toLong()), progress)
    }

    @Test fun copyToWithZeroIntervalReportsChunksWhoseTotalMatchesInput() {
        val bytes = ByteArray(20_000)
        val progress = mutableListOf<Long>()
        ByteArrayInputStream(bytes).copyTo(ByteArrayOutputStream(), 0) { progress += it }
        assertTrue(progress.size >= 2)
        assertEquals(bytes.size.toLong(), progress.sum())
    }

    @Test fun readFullyStopsAtEndAndHonorsOffsetAndLength() {
        val output = ByteArray(6) { 9 }
        assertEquals(3, ByteArrayInputStream(byteArrayOf(1, 2, 3)).readFully(output, 2, 4))
        assertArrayEquals(byteArrayOf(9, 9, 1, 2, 3, 9), output)
        assertEquals(0, ByteArrayInputStream(byteArrayOf(1)).readFully(output, 0, 0))
    }

    @Test fun interruptedCopyThrowsAndClearsInterruptStatus() {
        Thread.currentThread().interrupt()
        try {
            assertThrows(InterruptedIOException::class.java) {
                ByteArrayInputStream(byteArrayOf(1)).copyTo(ByteArrayOutputStream(), 0, null)
            }
            assertFalse(Thread.currentThread().isInterrupted)
        } finally {
            Thread.interrupted()
        }
    }
}
