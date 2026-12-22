/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import io.mockk.every
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import java.io.File
import java.io.IOException
import java8.nio.file.Paths
import kotlin.random.Random
import me.zhanghai.android.files.R
import me.zhanghai.android.files.trash.Trash
import me.zhanghai.android.files.trash.TrashEntry
import me.zhanghai.android.files.vault.Vault
import me.zhanghai.android.files.vault.clearVault
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Putting files back from the trash and the vault, and deleting into the trash. Those jobs name the original
 * location with Paths.get(), the device's Linux file system; here that is the test file system on the same folders.
 */
class RestoreFileJobTest : FileJobTestBase() {
    @Before
    fun useTestFileSystemForPathsGet() {
        mockkStatic(Paths::class)
        every { Paths.get(any<String>(), *anyVararg<String>()) } answers { fs.getPath(firstArg()) }
        clearVault()
    }

    @After
    fun restorePathsGet() {
        unmockkStatic(Paths::class)
        unmockkObject(Trash)
        clearVault()
    }

    private fun trashed(name: String, content: String): TrashEntry =
        TrashEntry("1-$name", folder.root.path, File(folder.root, "docs/$name").path, 1).also {
            it.file.parentFile!!.mkdirs()
            it.infoFile.parentFile!!.mkdirs()
            it.file.writeText(content)
            it.infoFile.writeText("info")
        }

    private fun docs(): Map<String, String> = tree(dir("docs"))

    @Test
    fun restoreFromTrashPutsTheFileBackAndForgetsIt() {
        val entry = trashed("a.txt", "data")

        RestoreTrashJob(listOf(entry)).runJobOk()

        assertEquals(mapOf("a.txt" to "data"), docs())
        assertFalse(entry.file.exists())
        assertFalse(entry.infoFile.exists())
    }

    @Test
    fun restoreFromTrashNeverOverwritesAFileWithTheSameName() {
        val entry = trashed("a.txt", "trashed")
        file("docs/a.txt", "newer")

        RestoreTrashJob(listOf(entry)).runJob()
        android.os.Looper.getMainLooper().let { org.robolectric.Shadows.shadowOf(it).idle() }

        assertEquals(mapOf("a.txt" to "newer", "a (1).txt" to "trashed"), docs())
        // The renamed result is announced, so the file does not seem lost.
        assertEquals(
            "“a.txt” already exists here. Restored as “a (1).txt”.",
            org.robolectric.shadows.ShadowToast.getTextOfLatestToast()
        )
    }

    @Test
    fun severalRenamedFilesAreAnnouncedInOneToast() {
        // Android keeps at most five queued toasts: one per file lost the rest (#411).
        val entries = listOf("a.txt", "b.txt", "c.txt").map { name ->
            file("docs/$name", "newer")
            trashed(name, "trashed")
        }

        RestoreTrashJob(entries).runJob()
        android.os.Looper.getMainLooper().let { org.robolectric.Shadows.shadowOf(it).idle() }

        assertEquals(1, org.robolectric.shadows.ShadowToast.shownToastCount())
        assertEquals(
            "3 files were restored under new names because their names were already taken.",
            org.robolectric.shadows.ShadowToast.getTextOfLatestToast()
        )
    }

    @Test
    fun restoreFromTrashThatFailsIsSkippedOrCancelled() {
        val gone = trashed("gone.txt", "x").apply { file.delete() }
        val second = trashed("b.txt", "b")
        val skip = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        RestoreTrashJob(listOf(gone, second)).runJobOk(skip)

        assertEquals(listOf(string(R.string.file_job_restore_trash_error_title)), skip.errors)
        assertEquals(mapOf("b.txt" to "b"), docs())
        assertTrue(gone.infoFile.exists())

        val third = trashed("c.txt", "c")
        val cancel = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEUTRAL) }
        RestoreTrashJob(listOf(gone, third)).runJobOk(cancel)

        assertEquals(mapOf("b.txt" to "b"), docs())
        assertTrue(third.file.exists())
    }

    @Test
    fun restoreFromVaultWritesTheFileAndThenDropsTheVaultCopy() {
        val bytes = Random(11).nextBytes(90_000)
        val entry = Vault.store.add(File(folder.root, "docs/secret.bin").path, bytes.inputStream())

        // "docs" is gone as well and is created again.
        RestoreVaultJob(listOf(entry)).runJobOk()

        assertArrayEquals(bytes, File(folder.root, "docs/secret.bin").readBytes())
        assertEquals(setOf("secret.bin"), docs().keys)
        assertEquals(emptyList<Any>(), Vault.store.entries())
    }

    @Test
    fun restoreFromVaultRecreatesSeveralMissingFolders() {
        val entry = Vault.store.add(File(folder.root, "docs/trip/day 1/a.txt").path, "a".byteInputStream())

        RestoreVaultJob(listOf(entry)).runJobOk()

        assertEquals("a", File(folder.root, "docs/trip/day 1/a.txt").readText())
    }

    @Test
    fun restoreFromTrashRecreatesSeveralMissingFolders() {
        val entry = TrashEntry("1-a", folder.root.path, File(folder.root, "docs/trip/day 1/a.txt").path, 1).also {
            it.file.parentFile!!.mkdirs()
            it.infoFile.parentFile!!.mkdirs()
            it.file.writeText("a")
            it.infoFile.writeText("info")
        }

        RestoreTrashJob(listOf(entry)).runJobOk()

        assertEquals("a", File(folder.root, "docs/trip/day 1/a.txt").readText())
    }

    @Test
    fun restoreFromVaultNeverOverwritesAFileWithTheSameName() {
        val entry = Vault.store.add(File(folder.root, "docs/a.txt").path, "vault".byteInputStream())
        file("docs/a.txt", "newer")

        RestoreVaultJob(listOf(entry)).runJobOk()

        assertEquals(mapOf("a.txt" to "newer", "a (1).txt" to "vault"), docs())
    }

    @Test(timeout = 60_000)
    fun restoreFromVaultNeverTouchesAFileUnderThePartName() {
        val entry = Vault.store.add(File(folder.root, "docs/a.txt").path, "vault".byteInputStream())
        val other = file("docs/.a.txt.ordo-part", "other")
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        RestoreVaultJob(listOf(entry)).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertEquals("other", other.readText())
        assertEquals(listOf(entry.id), Vault.store.entries().map { it.id })
        assertFalse(File(folder.root, "docs/a.txt").exists())
    }

    @Test(timeout = 60_000)
    fun restoreFromVaultNeverWritesThroughASymlinkUnderThePartName() {
        val entry = Vault.store.add(File(folder.root, "docs/a.txt").path, "vault".byteInputStream())
        val victim = file("victim.txt", "victim")
        dir("docs")
        java.nio.file.Files.createSymbolicLink(File(folder.root, "docs/.a.txt.ordo-part").toPath(), victim.toPath())
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        RestoreVaultJob(listOf(entry)).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertEquals("victim", victim.readText())
        assertEquals(listOf(entry.id), Vault.store.entries().map { it.id })
    }

    @Test
    fun restoreFromVaultThatCannotWriteKeepsTheVaultCopy() {
        val entry = Vault.store.add(File(folder.root, "docs/a.txt").path, "vault".byteInputStream())
        dir("docs").apply {
            setWritable(false)
            assumeLocked(canWrite())
        }
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        RestoreVaultJob(listOf(entry)).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertEquals(listOf(entry.id), Vault.store.entries().map { it.id })
        assertEquals(emptyMap<String, String>(), docs())
    }

    private fun trashThatFails() {
        mockkObject(Trash)
        every { Trash.isEnabled } returns true
        every { Trash.canTrash(any()) } returns true
        every { Trash.moveToTrash(any()) } throws IOException("Trash is full")
    }

    @Test
    fun deleteMovesToTheTrashInsteadOfDeleting() {
        mockkObject(Trash)
        every { Trash.isEnabled } returns true
        every { Trash.canTrash(any()) } returns true
        every { Trash.moveToTrash(any()) } answers { firstArg() }
        val doc = file("docs/a.txt")

        DeleteFileJob(listOf(doc.path())).runJobOk()

        verify { Trash.moveToTrash(doc.path()) }
        assertTrue(doc.exists())
    }

    @Test
    fun fileThatCannotReachTheTrashIsKeptWhenSkipped() {
        trashThatFails()
        val doc = file("docs/a.txt")
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.POSITIVE) }

        DeleteFileJob(listOf(doc.path())).runJobOk(prompts)

        assertEquals(listOf(string(R.string.file_job_trash_error_title)), prompts.errors)
        assertTrue(doc.exists())
    }

    @Test
    fun fileThatCannotReachTheTrashIsDeletedOnlyWhenTheUserSaysSo() {
        trashThatFails()
        val doc = file("docs/a.txt")
        val other = file("docs/b.txt")
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEUTRAL) }

        DeleteFileJob(listOf(doc.path(), other.path())).runJobOk(prompts)

        // "Delete permanently" is asked for every file, never applied to all.
        assertEquals(2, prompts.errors.size)
        assertEquals(emptyMap<String, String>(), docs())
    }

    @Test
    fun trashErrorsSkippedForAllOrCancelledKeepEverything() {
        trashThatFails()
        val doc = file("docs/a.txt")
        val other = file("docs/b.txt")
        val skipAll = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.POSITIVE, all = true) }

        DeleteFileJob(listOf(doc.path(), other.path())).runJobOk(skipAll)
        assertEquals(1, skipAll.errors.size)

        val cancel = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }
        DeleteFileJob(listOf(doc.path(), other.path())).runJobOk(cancel)
        assertEquals(1, cancel.errors.size)

        val dismissed = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.CANCELED) }
        DeleteFileJob(listOf(doc.path(), other.path())).runJobOk(dismissed)
        assertEquals(2, dismissed.errors.size)

        assertEquals(mapOf("a.txt" to "docs/a.txt", "b.txt" to "docs/b.txt"), docs())
    }
}
