/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WriteFileAtomicTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun write(file: File, temp: File, failWhileWriting: Boolean) =
        writeReplacing(
            {
                temp.writeText("new")
                if (failWhileWriting) {
                    throw IOException("disk full")
                }
            },
            {
                Files.move(
                    temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            },
            { Files.deleteIfExists(temp.toPath()) }
        )

    @Test
    fun failedWriteLeavesOriginalAndNoTempFile() {
        val file = folder.newFile("a.txt").apply { writeText("old") }
        val temp = File(folder.root, ".a.txt.ordo-tmp")
        try {
            write(file, temp, true)
            throw AssertionError("expected IOException")
        } catch (e: IOException) {
            assertEquals("disk full", e.message)
        }
        assertEquals("old", file.readText())
        assertFalse(temp.exists())
    }

    @Test
    fun successfulWriteReplacesOriginal() {
        val file = folder.newFile("a.txt").apply { writeText("old") }
        val temp = File(folder.root, ".a.txt.ordo-tmp")
        write(file, temp, false)
        assertEquals("new", file.readText())
        assertFalse(temp.exists())
    }

    @Test
    fun failedMoveCleansUp() {
        var cleaned = false
        try {
            writeReplacing({}, { throw IOException("move") }, { cleaned = true })
        } catch (e: IOException) {
            assertTrue(cleaned)
            return
        }
        throw AssertionError("expected IOException")
    }

    @Test
    fun externalTextSaveStaysOnValidatedDescriptors() {
        val jobs = File("src/main/java/me/zhanghai/android/files/filejob/FileJobs.kt").readText()
        val save = jobs.substringAfter("private fun FileJob.writeExternalTextFile(")
            .substringBefore("private fun validateExternalTextDescriptor(")
        assertTrue(save.contains("OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW"))
        assertTrue(save.contains("OsConstants.S_ISDIR(Os.fstat(directory.fileDescriptor).st_mode)"))
        assertTrue(
            save.contains(
                "O_CREAT or OsConstants.O_EXCL or OsConstants.O_WRONLY or\n" +
                    "                OsConstants.O_NOFOLLOW"
            )
        )
        assertTrue(save.contains("FileOutputStream(temp.fileDescriptor)"))
        assertTrue(save.contains("Os.rename(tempPath, \"\$directoryPath/\$fileName\")"))
        assertTrue(save.contains("\"/proc/self/fd/\${directory.fd}\""))
        assertFalse(save.contains("newOutputStream()"))
        assertFalse(save.contains("moveTo("))
        assertFalse(save.contains("file.toString()"))
    }
}
