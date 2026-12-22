/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import java.io.File
import java.io.IOException
import java8.nio.file.StandardCopyOption
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Replacing a file on a network provider must never lose the old file before the new one is complete. */
class ForeignCopyMoveReplaceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val fileSystem = JvmTestFileSystems.newFileSystem()

    // The journal lives in app storage, which a plain JVM test does not have.
    @Before
    fun noJournal() {
        mockkStatic("me.zhanghai.android.files.provider.common.PartFileJournalKt")
        every { partFileJournal } returns null
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    private fun path(file: File) = fileSystem.getPath(file.absolutePath)

    private fun options(progress: MutableList<Long>? = null) =
        CopyOptions(true, false, false, true, 0, progress?.let { list -> { list += it } })

    private fun leftovers() = folder.root.list()!!.filter { it.contains(".ordo-") }

    @Test(timeout = 10_000)
    fun aFailedCopyKeepsTheTarget() {
        val target = folder.newFile("target.txt").apply { writeText("old") }
        assertThrows(IOException::class.java) {
            ForeignCopyMove.copyReplacing(path(target), options()) { part, _ ->
                File(part.toString()).writeText("ha")
                throw IOException("Connection lost")
            }
        }
        assertEquals("old", target.readText())
        assertEquals(emptyList<String>(), leftovers())
    }

    @Test(timeout = 10_000)
    fun aCompleteCopyReplacesTheTarget() {
        val target = folder.newFile("target.txt").apply { writeText("old") }
        ForeignCopyMove.copyReplacing(path(target), options()) { part, partOptions ->
            // The provider writes a new file, so it must not be told to replace one.
            assertFalse(partOptions.replaceExisting)
            File(part.toString()).writeText("new")
        }
        assertEquals("new", target.readText())
        assertEquals(emptyList<String>(), leftovers())
    }

    @Test(timeout = 10_000)
    fun moveReplacingPutsTheSourceInPlace() {
        val source = folder.newFile("source.txt").apply { writeText("new") }
        val target = folder.newFile("target.txt").apply { writeText("old") }
        val progress = mutableListOf<Long>()
        ForeignCopyMove.moveReplacing(path(source), path(target), 3, options(progress))
        assertFalse(source.exists())
        assertEquals("new", target.readText())
        assertEquals(listOf(3L), progress)
        assertEquals(emptyList<String>(), leftovers())
    }

    @Test(timeout = 10_000)
    fun anUploadFailingOnCloseKeepsTheTargetAndLeavesNoPartFile() {
        val sourceFile = folder.newFile("source.txt").apply { writeText("new") }
        val targetFile = folder.newFile("target.txt").apply { writeText("old") }
        val targetFileSystem = JvmTestFileSystems.newFileSystem()
        targetFileSystem.testProvider.failCloseAfterWrite = true
        assertThrows(IOException::class.java) {
            ForeignCopyMove.copy(
                path(sourceFile), targetFileSystem.getPath(targetFile.absolutePath),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
        assertEquals("old", targetFile.readText())
        assertEquals(emptyList<String>(), leftovers())
    }

    @Test(timeout = 10_000)
    fun anUploadFailingOnCloseLeavesNoTruncatedFile() {
        val sourceFile = folder.newFile("source.txt").apply { writeText("new") }
        val targetFile = File(folder.root, "target.txt")
        val targetFileSystem = JvmTestFileSystems.newFileSystem()
        targetFileSystem.testProvider.failCloseAfterWrite = true
        assertThrows(IOException::class.java) {
            ForeignCopyMove.copy(path(sourceFile), targetFileSystem.getPath(targetFile.absolutePath))
        }
        assertFalse(targetFile.exists())
    }
}
