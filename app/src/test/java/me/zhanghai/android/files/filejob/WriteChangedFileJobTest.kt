/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import android.os.Looper
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** The text editor's save asks before it replaces a file another app changed after it was read. */
class WriteChangedFileJobTest : FileJobTestBase() {
    @Test(timeout = 60_000)
    fun unchangedFileIsWrittenWithoutAQuestion() {
        val target = file("a.txt", "old")
        val stamp = target.path().writeStamp()

        val prompts = WriteFileJob(target.path(), "new".toByteArray(), null, null, stamp).runJobOk()

        assertEquals("new", target.readText())
        assertTrue(prompts.errors.isEmpty())
    }

    @Test(timeout = 60_000)
    fun changedFileIsKeptWhenTheUserCancels() {
        val target = file("a.txt", "old")
        val stamp = target.path().writeStamp()
        target.writeText("other app")
        target.setLastModified(target.lastModified() + 5_000)
        var result: Boolean? = null
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        WriteFileJob(target.path(), "new".toByteArray(), { result = it }, null, stamp).runJobOk(prompts)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(listOf(string(R.string.file_job_write_changed_title)), prompts.errors)
        assertEquals("other app", target.readText())
        assertEquals(false, result)
    }

    @Test(timeout = 60_000)
    fun changedFileIsReplacedWhenTheUserConfirms() {
        val target = file("a.txt", "old")
        val stamp = target.path().writeStamp()
        target.writeText("other app")
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.POSITIVE) }

        WriteFileJob(target.path(), "new".toByteArray(), null, null, stamp).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertEquals("new", target.readText())
    }

    @Test(timeout = 60_000)
    fun removedFileCountsAsChanged() {
        val target = file("a.txt", "old")
        val stamp = target.path().writeStamp()
        target.delete()
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        WriteFileJob(target.path(), "new".toByteArray(), null, null, stamp).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertTrue(!target.exists())
    }
}
