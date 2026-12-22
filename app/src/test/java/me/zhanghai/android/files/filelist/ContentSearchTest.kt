/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import java.io.File
import java.io.IOException
import me.zhanghai.android.files.filejob.NioTestFileSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ContentSearchTest {
    private fun stream(text: String) = text.toByteArray().inputStream()

    @Test
    fun plainQueryIsLiteralAndCaseInsensitive() {
        val search = ContentSearch("a.b", false, true)
        assertTrue(search.nameMatches("XA.Bx"))
        assertFalse(search.nameMatches("axb"))
    }

    @Test
    fun regexQuery() {
        val search = ContentSearch("^rech\\d+\\.pdf$", true, false)
        assertTrue(search.nameMatches("Rech2024.pdf"))
        assertFalse(search.nameMatches("Rech2024.pdf.bak"))
    }

    @Test
    fun invalidRegexFallsBackToLiteral() {
        val search = ContentSearch("a(b", true, false)
        assertTrue(search.nameMatches("xa(by"))
    }

    @Test
    fun contentMatchesTextNotBinary() {
        val search = ContentSearch("Rechnung", false, true)
        assertTrue(search.contentMatches(stream("Zeile 1\nDie RECHNUNG folgt\n")))
        assertFalse(search.contentMatches(stream("nichts hier\n")))
        val binary = ByteArray(100) { if (it == 10) 0 else 'R'.code.toByte() } +
            "Rechnung".toByteArray()
        assertFalse(search.contentMatches(binary.inputStream()))
    }

    @get:Rule
    val temporary = TemporaryFolder()

    private val fs = NioTestFileSystem()

    private fun search(root: File): List<String> {
        val found = mutableListOf<String>()
        ContentSearch("needle", false, true).search(fs.path(root), 0L) { paths ->
            found += paths.map { it.fileName.toString() }
        }
        return found
    }

    @Test
    fun aMissingSearchRootIsAnErrorNotAnEmptyResult() {
        // "No results" for a folder that is gone hid the error.
        assertThrows(IOException::class.java) { search(File(temporary.root, "missing")) }
    }

    @Test
    fun anUnreadableSubfolderIsSkipped() {
        val root = temporary.newFolder("root")
        File(root, "needle.txt").writeText("x")
        File(root, "locked").apply { mkdir(); setReadable(false) }
        try {
            assertEquals(listOf("needle.txt"), search(root))
        } finally {
            File(root, "locked").setReadable(true)
        }
    }
}
