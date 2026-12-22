/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import java.io.File
import kotlin.random.Random
import me.zhanghai.android.files.vault.Vault
import me.zhanghai.android.files.vault.clearVault
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Moving into the vault: the file is there encrypted, and the original is gone only once the copy is safe. */
class VaultFileJobTest : FileJobTestBase() {
    @Before
    fun emptyVault() = clearVault()

    @After
    fun emptyVaultAfter() = clearVault()

    @Test
    fun moveToVaultStoresTheContentAndRemovesTheOriginal() {
        val bytes = Random(9).nextBytes(70_000)
        val source = File(folder.root, "secret.bin").apply { writeBytes(bytes) }

        MoveToVaultJob(listOf(source.path())).runJobOk()

        val entry = Vault.store.entries().single()
        assertEquals(source.path, entry.originalPath)
        assertArrayEquals(bytes, Vault.store.open(entry).use { it.readBytes() })
        assertFalse(source.exists())
    }

    @Test
    fun originalThatCannotBeDeletedStaysAndLeavesNoVaultCopy() {
        val parent = File(folder.root, "locked").apply { mkdirs() }
        val source = File(parent, "secret.txt").apply { writeText("secret") }
        parent.setWritable(false)
        assumeLocked(parent.canWrite())
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        MoveToVaultJob(listOf(source.path())).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertTrue(source.exists())
        assertEquals(emptyList<Any>(), Vault.store.entries())
    }

    @Test
    fun missingFileIsSkippedAndTheRestMoved() {
        val missing = File(folder.root, "gone.txt")
        val present = File(folder.root, "here.txt").apply { writeText("here") }
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        MoveToVaultJob(listOf(missing.path(), present.path())).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertEquals(listOf("here.txt"), Vault.store.entries().map { it.name })
        assertFalse(present.exists())
    }

    @Test
    fun cancelOnAVaultErrorStopsTheJob() {
        val missing = File(folder.root, "gone.txt")
        val present = File(folder.root, "here.txt").apply { writeText("here") }
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEUTRAL) }

        MoveToVaultJob(listOf(missing.path(), present.path())).runJobOk(prompts)

        assertTrue(present.exists())
        assertEquals(emptyList<Any>(), Vault.store.entries())
    }
}
