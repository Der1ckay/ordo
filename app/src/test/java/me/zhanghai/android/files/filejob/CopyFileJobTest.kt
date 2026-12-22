/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import android.os.Looper
import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import me.zhanghai.android.files.R
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast

/** Copying real files: what lands in the target, what the source keeps, and what a cancel leaves behind. */
class CopyFileJobTest : FileJobTestBase() {
    private val big = Random(3).nextBytes(300_000)

    @Test
    fun copiesFilesAndNestedFoldersWithTheirContent() {
        val album = dir("src/album")
        file("a.txt", parent = album)
        file("sub/b.txt", parent = album)
        file("sub/deep/c.txt", parent = album)
        dir("empty", album)
        File(album, "big.bin").writeBytes(big)
        val note = file("src/note.txt")
        val target = dir("target")
        val sourceBefore = tree(dir("src"))

        CopyFileJob(listOf(album.path(), note.path()), target.path()).runJobOk()

        assertEquals(
            mapOf(
                "album" to "/", "album/a.txt" to "a.txt", "album/sub" to "/", "album/sub/b.txt" to "sub/b.txt",
                "album/sub/deep" to "/", "album/sub/deep/c.txt" to "sub/deep/c.txt", "album/empty" to "/",
                "album/big.bin" to String(big), "note.txt" to "src/note.txt"
            ),
            tree(target)
        )
        assertArrayEquals(big, File(target, "album/big.bin").readBytes())
        assertEquals(sourceBefore, tree(dir("src")))
    }

    @Test
    fun copyKeepsTheModificationTime() {
        val source = file("src/a.txt")
        source.setLastModified(1_600_000_000_000)
        val target = dir("target")

        CopyFileJob(listOf(source.path()), target.path()).runJobOk()

        assertEquals(1_600_000_000_000, File(target, "a.txt").lastModified())
    }

    @Test
    fun symbolicLinkIsCopiedAsALink() {
        val link = File(dir("src"), "link")
        Files.createSymbolicLink(link.toPath(), File("elsewhere/x").toPath())
        val target = dir("target")

        CopyFileJob(listOf(link.path()), target.path()).runJobOk()

        val copy = File(target, "link").toPath()
        assertTrue(Files.isSymbolicLink(copy))
        assertEquals("elsewhere/x", Files.readSymbolicLink(copy).toString())
    }

    @Test
    fun copyIntoTheSameFolderMakesNumberedDuplicates() {
        val parent = dir("src")
        val photo = file("photo.jpg", "jpeg", parent)
        val folder = dir("v1.2", parent)
        file("inner.txt", parent = folder)
        val dotFile = file(".bashrc", "alias", parent)

        CopyFileJob(listOf(photo.path(), folder.path(), dotFile.path()), parent.path()).runJobOk()

        assertEquals(
            mapOf(
                "photo.jpg" to "jpeg", "photo (1).jpg" to "jpeg", "v1.2" to "/", "v1.2/inner.txt" to "inner.txt",
                "v1.2 (1)" to "/", "v1.2 (1)/inner.txt" to "inner.txt", ".bashrc" to "alias", ".bashrc (1)" to "alias"
            ),
            tree(parent)
        )
    }

    @Test
    fun copyIntoItsOwnSubfolderIsRefusedAndSkipped() {
        val album = dir("album")
        file("a.txt", parent = album)
        val sub = dir("sub", album)
        val before = tree(album)
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.POSITIVE) }

        CopyFileJob(listOf(album.path()), sub.path()).runJobOk(prompts)

        assertEquals(listOf(string(R.string.file_job_cannot_copy_into_itself_title)), prompts.errors)
        assertEquals(before, tree(album))
    }

    @Test
    fun cancelOnTheIntoItselfQuestionStopsTheJob() {
        val album = dir("album")
        val sub = dir("sub", album)
        val other = file("other.txt")
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        CopyFileJob(listOf(album.path(), other.path()), sub.path()).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertEquals(emptyMap<String, String>(), tree(sub))
    }

    @Test
    fun cancelMidFileLeavesNoHalfFileAndStopsTheJob() {
        val source = dir("src")
        val first = file("1.txt", parent = source)
        val half = File(source, "2.bin").apply { writeBytes(big) }
        val last = file("3.txt", parent = source)
        val target = dir("target")
        // FileJobService cancels by interrupting the job's thread; here it happens while 2.bin is copied.
        fs.beforeRead = { if (it.fileName.toString() == half.name) Thread.currentThread().interrupt() }

        CopyFileJob(listOf(first.path(), half.path(), last.path()), target.path()).runJobOk()

        assertEquals(mapOf("1.txt" to "1.txt"), tree(target))
        assertArrayEquals(big, half.readBytes())
        assertFalse(Thread.interrupted())
    }

    @Test
    fun saveReplacesTheTargetAndSaysSo() {
        val source = file("src/a.txt", "new")
        val target = file("dst/a.txt", "old")

        SaveFileJob(source.path(), target.path()).runJobOk()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(mapOf("a.txt" to "new"), tree(target.parentFile!!))
        assertEquals(string(R.string.save_as_success_format, "a.txt", "dst"), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun writeReplacesTheContentAndReportsSuccess() {
        val target = file("a.txt", "old")
        var result: Boolean? = null

        WriteFileJob(target.path(), "new".toByteArray(), { result = it }).runJobOk()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("new", target.readText())
        assertEquals(true, result)
    }

    @Test
    fun writeThatFailsAndIsCancelledReportsFailure() {
        val target = File(folder.root, "missing/a.txt")
        var result: Boolean? = null
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        WriteFileJob(target.path(), "new".toByteArray(), { result = it }).runJobOk(prompts)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(1, prompts.errors.size)
        assertFalse(target.exists())
        assertEquals(false, result)
    }

    @Test
    fun writeRetriedAfterTheProblemIsFixedSucceeds() {
        val target = File(folder.root, "missing/a.txt")
        val prompts = ScriptedPrompts().apply {
            onError = { _, _ ->
                target.parentFile!!.mkdirs()
                ErrorResult(FileJobErrorAction.POSITIVE, false)
            }
        }

        WriteFileJob(target.path(), "new".toByteArray(), null).runJobOk(prompts)

        assertEquals("new", target.readText())
        assertNull(ShadowToast.getTextOfLatestToast())
    }
}

internal fun string(res: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().getString(res, *args)
