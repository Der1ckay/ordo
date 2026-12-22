/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import java.io.File
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeleteRenameCreateFileJobTest : FileJobTestBase() {
    @Test
    fun deleteRemovesFoldersRecursivelyAndNothingElse() {
        val album = dir("album")
        file("a.txt", parent = album)
        file("sub/deep/b.txt", parent = album)
        dir("empty", album)
        val note = file("note.txt")
        file("keep.txt")

        DeleteFileJob(listOf(album.path(), note.path()), permanently = true).runJobOk()

        assertEquals(mapOf("keep.txt" to "keep.txt"), tree(folder.root))
    }

    /** A file the job cannot delete stays, with the folders holding it; everything else goes. */
    @Test
    fun partialFailureSkippedForAllKeepsOnlyWhatCouldNotBeDeleted() {
        val album = dir("album")
        val locked = dir("locked", album)
        file("x.txt", parent = locked)
        file("y.txt", parent = album)
        locked.setWritable(false)
        assumeLocked(locked.canWrite())
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE, all = true) }

        DeleteFileJob(listOf(album.path()), permanently = true).runJobOk(prompts)

        assertEquals(listOf(string(R.string.file_job_delete_error_title)), prompts.errors)
        assertEquals(mapOf("album" to "/", "album/locked" to "/", "album/locked/x.txt" to "x.txt"), tree(folder.root))
    }

    @Test
    fun deleteRetriedAfterUnlockingRemovesEverything() {
        val album = dir("album")
        val locked = dir("locked", album)
        file("x.txt", parent = locked)
        locked.setWritable(false)
        assumeLocked(locked.canWrite())
        val prompts = ScriptedPrompts().apply {
            onError = { _, _ ->
                locked.setWritable(true)
                ErrorResult(FileJobErrorAction.POSITIVE, false)
            }
        }

        DeleteFileJob(listOf(album.path()), permanently = true).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertFalse(album.exists())
    }

    @Test
    fun cancelOnADeleteErrorStopsTheJob() {
        val locked = dir("locked")
        file("x.txt", parent = locked)
        locked.setWritable(false)
        assumeLocked(locked.canWrite())
        val later = file("later.txt")
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEUTRAL) }

        DeleteFileJob(listOf(locked.path(), later.path()), permanently = true).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertTrue(later.exists())
    }

    @Test
    fun deleteOfAFolderThatCannotBeListedAsksAndSkips() {
        val locked = dir("locked")
        file("x.txt", parent = locked)
        locked.setReadable(false)
        assumeLocked(locked.list() != null)
        val other = file("other.txt")
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        DeleteFileJob(listOf(locked.path(), other.path()), permanently = true).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertFalse(other.exists())
        locked.setReadable(true)
        assertTrue(File(locked, "x.txt").exists())
    }

    @Test
    fun renameKeepsTheContent() {
        val source = file("a.txt", "data")

        RenameFileJob(source.path(), "b.txt").runJobOk()

        assertEquals(mapOf("b.txt" to "data"), tree(folder.root))
    }

    @Test
    fun renameAFolderKeepsWhatIsInside() {
        val album = dir("album")
        file("x.txt", parent = album)

        RenameFileJob(album.path(), "photos").runJobOk()

        assertEquals(mapOf("photos" to "/", "photos/x.txt" to "x.txt"), tree(folder.root))
    }

    @Test
    fun caseOnlyRenameChangesTheName() {
        val source = file("Photo.JPG", "jpeg")

        RenameFileJob(source.path(), "photo.jpg").runJobOk()

        assertEquals(mapOf("photo.jpg" to "jpeg"), tree(folder.root))
    }

    @Test
    fun renameOntoATakenNameNeverOverwrites() {
        val source = file("a.txt", "a")
        file("b.txt", "b")
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        RenameFileJob(source.path(), "b.txt").runJobOk(prompts)

        assertEquals(listOf(string(R.string.file_job_rename_error_title_format, "a.txt")), prompts.errors)
        assertEquals(mapOf("a.txt" to "a", "b.txt" to "b"), tree(folder.root))
    }

    @Test
    fun renameRetriedAfterTheNameIsFreeSucceeds() {
        val source = file("a.txt", "a")
        val taken = file("b.txt", "b")
        val prompts = ScriptedPrompts().apply {
            onError = { _, _ ->
                taken.renameTo(File(folder.root, "c.txt"))
                ErrorResult(FileJobErrorAction.POSITIVE, false)
            }
        }

        RenameFileJob(source.path(), "b.txt").runJobOk(prompts)

        assertEquals(mapOf("b.txt" to "a", "c.txt" to "b"), tree(folder.root))
    }

    @Test
    fun createMakesAnEmptyFileOrFolder() {
        CreateFileJob(File(folder.root, "new.txt").path(), false).runJobOk()
        CreateFileJob(File(folder.root, "new folder").path(), true).runJobOk()

        assertEquals(mapOf("new.txt" to "", "new folder" to "/"), tree(folder.root))
    }

    @Test
    fun createOverAnExistingFileLeavesItAlone() {
        val existing = file("a.txt", "data")
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        CreateFileJob(existing.path(), false).runJobOk(prompts)
        CreateFileJob(existing.path(), true).runJobOk(prompts)

        assertEquals(List(2) { string(R.string.file_job_create_error_title) }, prompts.errors)
        assertEquals(mapOf("a.txt" to "data"), tree(folder.root))
    }

    @Test
    fun createRetriedAfterTheParentExistsSucceeds() {
        val target = File(folder.root, "missing/new.txt")
        val prompts = ScriptedPrompts().apply {
            onError = { _, _ ->
                target.parentFile!!.mkdirs()
                ErrorResult(FileJobErrorAction.POSITIVE, false)
            }
        }

        CreateFileJob(target.path(), false).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertTrue(target.isFile)
    }
}
