/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AppsViewModelTest {
    @Test
    fun backupFileName() {
        assertEquals("Maps 1.2 (com.maps)", AppsViewModel.backupFileName("Maps", "com.maps", "1.2"))
        assertEquals("Maps (com.maps)", AppsViewModel.backupFileName("Maps", "com.maps", null))
        assertEquals("a_b_c_d 1_2 (a.b)", AppsViewModel.backupFileName("a/b:c*d", "a.b", "1/2"))
        assertEquals("(a.b)", AppsViewModel.backupFileName(" ", "a.b", ""))
        assertEquals("(a.b)", AppsViewModel.backupFileName("..", "a.b", null))
        assertEquals("hidden (a.b)", AppsViewModel.backupFileName(".hidden", "a.b", null))
        // Two apps with the same label and version get two files.
        assertNotEquals(
            AppsViewModel.backupFileName("Notes", "com.one", "1.0"),
            AppsViewModel.backupFileName("Notes", "com.two", "1.0")
        )
    }

    @Test
    fun failedSplitBackupLeavesNoPartialFolder() {
        val dir = Files.createTempDirectory("apks").toFile()
        try {
            val base = File(dir, "base.apk").apply { writeText("base") }
            val missing = File(dir, "split_config.de.apk")
            val out = File(dir, "out")
            try {
                AppsViewModel.writeBackup(listOf(base, missing), out, "Notes 1.0 (com.one)")
                fail("expected an exception")
            } catch (e: Exception) {
            }
            assertFalse(File(out, "Notes 1.0 (com.one)").exists())
            val saved = AppsViewModel.writeBackup(listOf(base, base.copyTo(File(dir, "split.apk"))), out, "N")
            assertEquals(setOf("base.apk", "split.apk"), saved.list()!!.toSet())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun matchesQuery() {
        fun matches(query: String) = AppsViewModel.matchesQuery("Über Eats", "com.Ubercab.eats", query)
        assertTrue(matches(""))
        assertTrue(matches("  "))
        assertTrue(matches("eats"))
        assertTrue(matches("ÜBER e"))
        assertTrue(matches("uber"))
        assertTrue(matches("über"))
        assertTrue(matches(" Eats "))
        assertTrue(matches("ubercab"))
        assertTrue(matches("COM.UBER"))
        assertTrue(AppsViewModel.matchesQuery("Cafe", "a.b", "café"))
        assertFalse(matches("maps"))
        assertFalse(AppsViewModel.matchesQuery("Maps", "com.example.maps", "über"))
    }
}
