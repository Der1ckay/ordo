/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import me.zhanghai.android.files.provider.common.PosixFileModeBit
import me.zhanghai.android.files.provider.common.PosixGroup
import me.zhanghai.android.files.provider.common.PosixUser
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Permissions, owner, group and SELinux context, on one file or a whole tree. */
class AttributeFileJobTest : FileJobTestBase() {
    private val ownerOnly = setOf(
        PosixFileModeBit.OWNER_READ, PosixFileModeBit.OWNER_WRITE, PosixFileModeBit.OWNER_EXECUTE
    )

    private fun File.mode(): String = PosixFilePermissions.toString(Files.getPosixFilePermissions(toPath()))

    private fun File.uid(): Int = Files.getAttribute(toPath(), "unix:uid") as Int

    private fun File.gid(): Int = Files.getAttribute(toPath(), "unix:gid") as Int

    private fun album(): File = dir("album").also {
        file("a.txt", parent = it)
        file("sub/b.txt", parent = it)
    }

    @Test
    fun setModeRecursivelyChangesEveryFileAndFolder() {
        val album = album()

        SetFileModeJob(album.path(), ownerOnly, recursive = true, uppercaseX = false).runJobOk()

        album.walkTopDown().forEach { assertEquals(it.path, "rwx------", it.mode()) }
    }

    @Test
    fun setModeWithoutRecursionChangesOnlyTheFolder() {
        val album = album()
        val before = File(album, "a.txt").mode()

        SetFileModeJob(album.path(), ownerOnly, recursive = false, uppercaseX = false).runJobOk()

        assertEquals("rwx------", album.mode())
        assertEquals(before, File(album, "a.txt").mode())
    }

    @Test
    fun setModeSkipsSymbolicLinks() {
        val album = album()
        val target = file("outside.txt")
        val before = target.mode()
        Files.createSymbolicLink(File(album, "link").toPath(), target.toPath())

        SetFileModeJob(album.path(), ownerOnly, recursive = true, uppercaseX = false).runJobOk()

        assertEquals(before, target.mode())
    }

    @Test
    fun setOwnerToTheCurrentOwnerSucceeds() {
        val album = album()

        SetFileOwnerJob(album.path(), PosixUser(album.uid(), null), recursive = true).runJobOk()

        assertEquals(album.uid(), File(album, "sub/b.txt").uid())
    }

    @Test
    fun setOwnerThatIsNotAllowedAsksOnceWhenSkippedForAll() {
        val album = album()
        val uid = album.uid()
        assumeTrue("Root may change owners", uid != 0)
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE, all = true) }

        SetFileOwnerJob(album.path(), PosixUser(0, null), recursive = true).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        album.walkTopDown().forEach { assertEquals(uid, it.uid()) }
    }

    @Test
    fun setOwnerRetriedAndCancelledStopsAtTheFirstFile() {
        val album = album()
        assumeTrue("Root may change owners", album.uid() != 0)
        var answers = 0
        val prompts = ScriptedPrompts().apply {
            onError = { _, _ ->
                ErrorResult(if (++answers == 1) FileJobErrorAction.POSITIVE else FileJobErrorAction.NEUTRAL, false)
            }
        }

        SetFileOwnerJob(album.path(), PosixUser(0, null), recursive = true).runJobOk(prompts)

        assertEquals(2, prompts.errors.size)
    }

    @Test
    fun setGroupToTheCurrentGroupSucceeds() {
        val album = album()

        SetFileGroupJob(album.path(), PosixGroup(album.gid(), null), recursive = true).runJobOk()

        assertEquals(album.gid(), File(album, "sub/b.txt").gid())
    }

    @Test
    fun setGroupThatIsNotAllowedIsSkippedPerFile() {
        val album = album()
        val gid = album.gid()
        assumeTrue("Root may change groups", album.uid() != 0)
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.CANCELED) }

        // No user is a member of 65534's group ("nogroup") unless set up so on purpose.
        SetFileGroupJob(album.path(), PosixGroup(65534, null), recursive = true).runJobOk(prompts)

        assertEquals(4, prompts.errors.size)
        album.walkTopDown().forEach { assertEquals(gid, it.gid()) }
    }

    @Test
    fun setSeLinuxContextErrorsSkippedForAllAskOnce() {
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE, all = true) }

        SetFileSeLinuxContextJob(album().path(), "u:object_r:media_rw_data_file:s0", recursive = true)
            .runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
    }

    @Test
    fun setSeLinuxContextOnOneFileAsksForIt() {
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.CANCELED) }

        SetFileSeLinuxContextJob(file("a.txt").path(), "u:object_r:x:s0", recursive = false).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
    }

    @Test
    fun restoreSeLinuxContextCancelledStopsAtTheFirstFile() {
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEUTRAL) }

        RestoreFileSeLinuxContextJob(album().path(), recursive = true).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
    }

    @Test
    fun restoreSeLinuxContextSkippedPerFileAsksForEachOne() {
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        RestoreFileSeLinuxContextJob(album().path(), recursive = true).runJobOk(prompts)

        // album, a.txt, sub, sub/b.txt
        assertEquals(4, prompts.errors.size)
    }
}
