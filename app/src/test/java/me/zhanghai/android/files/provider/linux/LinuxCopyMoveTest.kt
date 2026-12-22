/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.linux

import java.io.File
import me.zhanghai.android.files.provider.common.toByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinuxCopyMoveTest {
    @Test
    fun partFileSitsNextToTheTarget() {
        assertEquals(
            "/storage/emulated/0/.photo.jpg.ordo-part".toByteString(),
            LinuxCopyMove.partFile("/storage/emulated/0/photo.jpg".toByteString())
        )
        assertEquals(
            ".name.ordo-part".toByteString(),
            LinuxCopyMove.partFile("name".toByteString())
        )
    }

    @Test
    fun partFileShortensNamesThatWouldExceedNameMax() {
        val name = "a".repeat(245).toByteString()
        val part = LinuxCopyMove.partFile("/storage/emulated/0/".toByteString() + name)
        val fileName = part.toString().substringAfterLast('/')
        assertTrue(fileName.length <= 255)
        assertTrue(fileName.startsWith(".ordo-part-"))
        assertTrue(LinuxCopyMove.isPartFileName(fileName.toByteString()))
    }

    @Test
    fun isPartFileNameMatchesHiddenPartFiles() {
        assertTrue(LinuxCopyMove.isPartFileName(".photo.jpg.ordo-part".toByteString()))
        assertTrue(LinuxCopyMove.isPartFileName(".ordo-part-deadbeef".toByteString()))
        assertFalse(LinuxCopyMove.isPartFileName("photo.jpg".toByteString()))
        assertFalse(LinuxCopyMove.isPartFileName("notes.ordo-part".toByteString()))
    }

    @Test
    fun newFileCopyCreatesTheTargetExclusively() {
        val source = File("src/main/java/me/zhanghai/android/files/provider/linux/LinuxCopyMove.kt")
            .readText()
        val copy = source
            .substringAfter("if (OsConstants.S_ISREG(sourceStat.st_mode))")
            .substringBefore("} else if (OsConstants.S_ISDIR(sourceStat.st_mode))")
        assertTrue(copy.contains("openExclusivePart"))
        assertTrue(source.contains("O_EXCL"))
        assertFalse(source.contains("removeLeftoverPartFiles"))
        assertFalse(source.contains("newDirectoryStream"))
        assertFalse(source.contains("hasRoomForPart"))
    }

    @Test
    fun newFileCopyDoesNotRenameOverAParallelTarget() {
        val copy = File("src/main/java/me/zhanghai/android/files/provider/linux/LinuxCopyMove.kt")
            .readText()
            .substringAfter("if (OsConstants.S_ISREG(sourceStat.st_mode))")
            .substringBefore("} else if (OsConstants.S_ISDIR(sourceStat.st_mode))")
        assertTrue(copy.contains("target to Syscall.open"))
        assertTrue(
            copy.contains("OsConstants.O_WRONLY or OsConstants.O_CREAT or OsConstants.O_EXCL")
        )
        assertFalse(copy.contains("renamePartOverTarget(dest, target, copyOptions.replaceExisting)"))
        val publish = copy.substringAfter("successful = true")
        assertTrue(publish.contains("if (copyOptions.replaceExisting)"))
        assertTrue(publish.contains("renamePartOverTarget(dest, target, true)"))
    }

    @Test
    fun sameInodeStillRenamesWhenOnlyTheSpellingDiffers() {
        val lower = "/sdcard/foto.jpg".toByteString()
        val mixed = "/sdcard/Foto.jpg".toByteString()
        assertTrue(LinuxCopyMove.sameInodeStillNeedsRename(lower, mixed))
        assertFalse(LinuxCopyMove.sameInodeStillNeedsRename(lower, lower))
    }

    @Test
    fun replacedSymlinkDoesNotThrowAfterASuccessfulRetry() {
        val symlink = File("src/main/java/me/zhanghai/android/files/provider/linux/LinuxCopyMove.kt")
            .readText()
            .substringAfter("} else if (OsConstants.S_ISLNK(sourceStat.st_mode))")
            .substringBefore("copyOptions.progressListener?.invoke(sourceStat.st_size)")
        val retry = symlink.substringAfter("e.errno == OsConstants.EEXIST && copyOptions.replaceExisting")
        // The original EEXIST is thrown only when there was no retry; otherwise a move keeps both.
        assertTrue(retry.substringAfter("Syscall.symlink(sourceTarget, target)").contains("} else {"))
        assertTrue(
            retry.substringAfter("} else {").contains("throw e.toFileSystemException(target.toString())")
        )
    }

    @Test
    fun xattrsAreReadFromTheSource() {
        val source = File("src/main/java/me/zhanghai/android/files/provider/linux/LinuxCopyMove.kt")
            .readText()
        assertTrue(source.contains("Syscall.lgetxattr(source, xattrName)"))
        assertFalse(source.contains("Syscall.lgetxattr(target, xattrName)"))
    }
}
