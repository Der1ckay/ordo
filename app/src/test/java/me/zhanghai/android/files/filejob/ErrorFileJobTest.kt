/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import java.io.File
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Test

/** A file that cannot be read or written, or that disappears: retry, skip, skip for all and cancel. */
class ErrorFileJobTest : FileJobTestBase() {
    private fun unreadable(file: File): File = file.apply {
        setReadable(false)
        assumeLocked(canRead())
    }

    @Test
    fun unreadableSourceIsSkippedAndTheRestCopied() {
        val locked = unreadable(file("src/a.txt"))
        val other = file("src/b.txt")
        val target = dir("target")
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        CopyFileJob(listOf(locked.path(), other.path()), target.path()).runJobOk(prompts)

        assertEquals(listOf(string(R.string.file_job_copy_error_title_format, "a.txt")), prompts.errors)
        assertEquals(mapOf("b.txt" to "src/b.txt"), tree(target))
    }

    @Test
    fun retryAfterTheSourceBecameReadableCopiesIt() {
        val locked = unreadable(file("src/a.txt"))
        val target = dir("target")
        val prompts = ScriptedPrompts().apply {
            onError = { _, _ ->
                locked.setReadable(true)
                ErrorResult(FileJobErrorAction.POSITIVE, false)
            }
        }

        CopyFileJob(listOf(locked.path()), target.path()).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertEquals(mapOf("a.txt" to "src/a.txt"), tree(target))
    }

    @Test
    fun cancelOnAnErrorStopsTheJob() {
        val locked = unreadable(file("src/a.txt"))
        val other = file("src/b.txt")
        val target = dir("target")
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEUTRAL) }

        CopyFileJob(listOf(locked.path(), other.path()), target.path()).runJobOk(prompts)

        assertEquals(emptyMap<String, String>(), tree(target))
    }

    @Test
    fun dismissedErrorDialogSkipsOnlyThisFile() {
        val locked = unreadable(file("src/a.txt"))
        val other = file("src/b.txt")
        val target = dir("target")
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.CANCELED) }

        CopyFileJob(listOf(locked.path(), other.path()), target.path()).runJobOk(prompts)

        assertEquals(mapOf("b.txt" to "src/b.txt"), tree(target))
    }

    @Test
    fun skipForAllAsksOnce() {
        val first = unreadable(file("src/a.txt"))
        val second = unreadable(file("src/b.txt"))
        val third = file("src/c.txt")
        val target = dir("target")
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE, all = true) }

        CopyFileJob(listOf(first.path(), second.path(), third.path()), target.path()).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertEquals(mapOf("c.txt" to "src/c.txt"), tree(target))
    }

    @Test
    fun unwritableTargetCopiesNothingAndSkipForAllAsksOnce() {
        val sources = listOf(file("src/a.txt").path(), file("src/b.txt").path())
        val target = dir("target").apply {
            setWritable(false)
            assumeLocked(canWrite())
        }
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE, all = true) }

        CopyFileJob(sources, target.path()).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertEquals(emptyMap<String, String>(), tree(target))
    }

    @Test
    fun unreadableFolderIsAskedAboutAndRetried() {
        val album = dir("src/album")
        file("x.txt", parent = album)
        album.setReadable(false)
        assumeLocked(album.list() != null)
        val target = dir("target")
        val prompts = ScriptedPrompts().apply {
            onError = { _, _ ->
                album.setReadable(true)
                ErrorResult(FileJobErrorAction.POSITIVE, false)
            }
        }

        CopyFileJob(listOf(album.path()), target.path()).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertEquals(mapOf("album" to "/", "album/x.txt" to "x.txt"), tree(target))
    }

    @Test
    fun unreadableFolderSkippedLeavesTheRest() {
        val source = dir("src")
        val album = dir("album", source)
        file("x.txt", parent = album)
        file("y.txt", parent = source)
        album.setReadable(false)
        assumeLocked(album.list() != null)
        val target = dir("target")
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        CopyFileJob(listOf(source.path()), target.path()).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertEquals(mapOf("src" to "/", "src/y.txt" to "y.txt"), tree(target))
    }

    @Test
    fun sourceThatVanishedMidJobIsAskedAboutAndSkipped() {
        val first = file("src/a.txt")
        val vanishing = file("src/b.txt")
        val last = file("src/c.txt")
        val target = dir("target")
        fs.beforeRead = { if (it.fileName.toString() == "a.txt") vanishing.delete() }
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        CopyFileJob(listOf(first.path(), vanishing.path(), last.path()), target.path()).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertEquals(mapOf("a.txt" to "src/a.txt", "c.txt" to "src/c.txt"), tree(target))
    }

    @Test
    fun crossVolumeMoveThatCannotDeleteTheSourceKeepsOnlyTheSource() {
        val source = dir("src")
        val moving = file("a.txt", "data", source)
        source.setWritable(false)
        assumeLocked(source.canWrite())
        val target = dir("target")
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        MoveFileJob(listOf(moving.path()), NioTestFileSystem().path(target)).runJobOk(prompts)

        assertEquals(listOf(string(R.string.file_job_move_error_title_format, "a.txt")), prompts.errors)
        assertEquals("data", moving.readText())
        assertEquals(emptyMap<String, String>(), tree(target))
    }
}
