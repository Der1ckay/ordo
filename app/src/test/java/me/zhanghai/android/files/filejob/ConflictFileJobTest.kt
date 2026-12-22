/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** A name that is taken in the target: every answer the conflict dialog offers, once and "for all". */
class ConflictFileJobTest : FileJobTestBase() {
    private fun copy(vararg names: String, prompts: ScriptedPrompts) {
        val sources = names.map { file("src/$it", "new $it").path() }
        CopyFileJob(sources, dir("target").path()).runJobOk(prompts)
    }

    @Test
    fun skipKeepsTheTargetAndCopiesTheRest() {
        file("target/a.txt", "old")
        val prompts = ScriptedPrompts().apply { answerConflicts(FileJobConflictAction.SKIP) }

        copy("a.txt", "b.txt", prompts = prompts)

        assertEquals(listOf("a.txt"), prompts.conflicts)
        assertEquals(mapOf("a.txt" to "old", "b.txt" to "new b.txt"), tree(dir("target")))
    }

    @Test
    fun replaceOverwritesWithoutLeavingTemporaryFiles() {
        file("target/a.txt", "old")
        val prompts = ScriptedPrompts().apply { answerConflicts(FileJobConflictAction.MERGE_OR_REPLACE) }

        copy("a.txt", prompts = prompts)

        assertEquals(mapOf("a.txt" to "new a.txt"), tree(dir("target")))
    }

    @Test
    fun renameKeepsBoth() {
        file("target/a.txt", "old")
        val prompts = ScriptedPrompts().apply {
            answerConflicts(FileJobConflictAction.RENAME, name = "a from src.txt")
        }

        copy("a.txt", prompts = prompts)

        assertEquals(mapOf("a.txt" to "old", "a from src.txt" to "new a.txt"), tree(dir("target")))
    }

    @Test
    fun renameToAnotherTakenNameAsksAgain() {
        file("target/a.txt", "old a")
        file("target/b.txt", "old b")
        val answers = ArrayDeque(
            listOf(
                ConflictResult(FileJobConflictAction.RENAME, "b.txt", false),
                ConflictResult(FileJobConflictAction.RENAME, "c.txt", false)
            )
        )
        val prompts = ScriptedPrompts().apply { onConflict = { _, _ -> answers.removeFirst() } }

        copy("a.txt", prompts = prompts)

        assertEquals(2, prompts.conflicts.size)
        assertEquals(mapOf("a.txt" to "old a", "b.txt" to "old b", "c.txt" to "new a.txt"), tree(dir("target")))
    }

    @Test
    fun replaceForAllAsksOnce() {
        listOf("a.txt", "b.txt", "c.txt").forEach { file("target/$it", "old") }
        val prompts = ScriptedPrompts().apply {
            answerConflicts(FileJobConflictAction.MERGE_OR_REPLACE, all = true)
        }

        copy("a.txt", "b.txt", "c.txt", prompts = prompts)

        assertEquals(1, prompts.conflicts.size)
        assertEquals(
            mapOf("a.txt" to "new a.txt", "b.txt" to "new b.txt", "c.txt" to "new c.txt"),
            tree(dir("target"))
        )
    }

    @Test
    fun skipForAllAsksOnce() {
        listOf("a.txt", "b.txt").forEach { file("target/$it", "old") }
        val prompts = ScriptedPrompts().apply { answerConflicts(FileJobConflictAction.SKIP, all = true) }

        copy("a.txt", "b.txt", "c.txt", prompts = prompts)

        assertEquals(1, prompts.conflicts.size)
        assertEquals(mapOf("a.txt" to "old", "b.txt" to "old", "c.txt" to "new c.txt"), tree(dir("target")))
    }

    @Test
    fun cancelStopsTheWholeJob() {
        file("target/a.txt", "old")
        val prompts = ScriptedPrompts().apply { answerConflicts(FileJobConflictAction.CANCEL) }

        copy("a.txt", "b.txt", prompts = prompts)

        assertEquals(mapOf("a.txt" to "old"), tree(dir("target")))
    }

    @Test
    fun dismissedDialogSkipsOnlyThisFile() {
        file("target/a.txt", "old")
        val prompts = ScriptedPrompts().apply { answerConflicts(FileJobConflictAction.CANCELED) }

        copy("a.txt", "b.txt", prompts = prompts)

        assertEquals(mapOf("a.txt" to "old", "b.txt" to "new b.txt"), tree(dir("target")))
    }

    @Test
    fun mergeFoldersAsksAgainForFilesInside() {
        file("target/album/a.txt", "old")
        file("target/album/x.txt", "x")
        val album = dir("src/album")
        file("a.txt", "new", album)
        file("b.txt", "b", album)
        val prompts = ScriptedPrompts().apply {
            onConflict = { source, _ ->
                val action = if (source.attributesNoFollowLinks.isDirectory) {
                    FileJobConflictAction.MERGE_OR_REPLACE
                } else {
                    FileJobConflictAction.SKIP
                }
                ConflictResult(action, null, false)
            }
        }

        CopyFileJob(listOf(album.path()), dir("target").path()).runJobOk(prompts)

        assertEquals(listOf("album", "a.txt"), prompts.conflicts)
        assertEquals(
            mapOf("album" to "/", "album/a.txt" to "old", "album/x.txt" to "x", "album/b.txt" to "b"),
            tree(dir("target"))
        )
    }

    @Test
    fun mergeForAllMergesEveryFolderWithoutAsking() {
        file("target/one/keep.txt", "keep")
        dir("target/two")
        file("src/one/new.txt", "1")
        file("src/two/new.txt", "2")
        val prompts = ScriptedPrompts().apply {
            answerConflicts(FileJobConflictAction.MERGE_OR_REPLACE, all = true)
        }

        CopyFileJob(listOf(dir("src/one").path(), dir("src/two").path()), dir("target").path()).runJobOk(prompts)

        assertEquals(1, prompts.conflicts.size)
        assertEquals(
            mapOf("one" to "/", "one/keep.txt" to "keep", "one/new.txt" to "1", "two" to "/", "two/new.txt" to "2"),
            tree(dir("target"))
        )
    }

    @Test
    fun fileOverFolderCannotBeReplacedSoReplaceSkipsIt() {
        file("target/a/inside.txt", "inside")
        val prompts = ScriptedPrompts().apply { answerConflicts(FileJobConflictAction.MERGE_OR_REPLACE) }

        copy("a", prompts = prompts)

        assertEquals(mapOf("a" to "/", "a/inside.txt" to "inside"), tree(dir("target")))
    }

    @Test
    fun skipForAllOnAKindMismatchSkipsLaterMismatchesToo() {
        file("target/a/inside.txt", "inside")
        file("target/b/inside.txt", "inside")
        val prompts = ScriptedPrompts().apply { answerConflicts(FileJobConflictAction.SKIP, all = true) }

        copy("a", "b", prompts = prompts)

        assertEquals(1, prompts.conflicts.size)
        assertEquals(
            mapOf("a" to "/", "a/inside.txt" to "inside", "b" to "/", "b/inside.txt" to "inside"),
            tree(dir("target"))
        )
    }

    @Test
    fun renamingAFolderPutsItsContentIntoTheRenamedFolder() {
        file("target/album/x.txt", "x")
        file("src/album/a.txt", "a")
        val prompts = ScriptedPrompts().apply {
            answerConflicts(FileJobConflictAction.RENAME, name = "album 2")
        }

        CopyFileJob(listOf(dir("src/album").path()), dir("target").path()).runJobOk(prompts)

        assertEquals(
            mapOf("album" to "/", "album/x.txt" to "x", "album 2" to "/", "album 2/a.txt" to "a"),
            tree(dir("target"))
        )
    }

    @Test
    fun movingARenamedFolderPutsItsContentIntoTheRenamedFolder() {
        file("target/album/x.txt", "x")
        file("src/album/a.txt", "a")
        val prompts = ScriptedPrompts().apply {
            answerConflicts(FileJobConflictAction.RENAME, name = "album 2")
        }

        MoveFileJob(listOf(dir("src/album").path()), NioTestFileSystem().path(dir("target"))).runJobOk(prompts)

        assertEquals(
            mapOf("album" to "/", "album/x.txt" to "x", "album 2" to "/", "album 2/a.txt" to "a"),
            tree(dir("target"))
        )
        assertEquals(emptyMap<String, String>(), tree(dir("src")))
    }

    @Test
    fun cancelWhileReplacingKeepsTheOldFile() {
        file("target/a.bin", "old")
        val source = File(dir("src"), "a.bin").apply { writeBytes(ByteArray(200_000) { it.toByte() }) }
        fs.beforeRead = { Thread.currentThread().interrupt() }
        val prompts = ScriptedPrompts().apply { answerConflicts(FileJobConflictAction.MERGE_OR_REPLACE) }

        CopyFileJob(listOf(source.path()), dir("target").path()).runJobOk(prompts)

        assertEquals(mapOf("a.bin" to "old"), tree(dir("target")))
    }

    @Test
    fun replaceOnAnotherVolumeOverwritesAndRemovesTheSource() {
        file("target/a.txt", "old")
        val source = file("src/a.txt", "new")
        val prompts = ScriptedPrompts().apply { answerConflicts(FileJobConflictAction.MERGE_OR_REPLACE) }

        MoveFileJob(listOf(source.path()), NioTestFileSystem().path(dir("target"))).runJobOk(prompts)

        assertEquals(mapOf("a.txt" to "new"), tree(dir("target")))
        assertEquals(emptyMap<String, String>(), tree(dir("src")))
    }

    @Test
    fun moveWithReplaceOverwritesAndRemovesTheSource() {
        file("target/a.txt", "old")
        val source = file("src/a.txt", "new")
        val prompts = ScriptedPrompts().apply { answerConflicts(FileJobConflictAction.MERGE_OR_REPLACE) }

        MoveFileJob(listOf(source.path()), dir("target").path()).runJobOk(prompts)

        assertEquals(listOf("a.txt"), prompts.conflicts)
        assertEquals(mapOf("a.txt" to "new"), tree(dir("target")))
        assertEquals(emptyMap<String, String>(), tree(dir("src")))
    }

    @Test
    fun moveWithSkipLeavesBothUntouched() {
        file("target/a.txt", "old")
        val source = file("src/a.txt", "new")
        val prompts = ScriptedPrompts().apply { answerConflicts(FileJobConflictAction.SKIP) }

        MoveFileJob(listOf(source.path()), dir("target").path()).runJobOk(prompts)

        assertEquals(mapOf("a.txt" to "old"), tree(dir("target")))
        assertEquals(mapOf("a.txt" to "new"), tree(dir("src")))
    }
}
