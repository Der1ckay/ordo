/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Copying into the source's own folder must pick a free name and never one that is taken. */
class DuplicateNameTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val job = CopyFileJob(emptyList(), JvmTestFileSystem.path(File("/")))

    private fun duplicateOf(file: File): String =
        job.getTargetPathForDuplicate(JvmTestFileSystem.path(file)).also {
            assertEquals(file.parent, it.parent.toString())
        }.fileName.toString()

    @Test
    fun fileGetsNumberBeforeItsExtension() {
        assertEquals("photo (1).jpg", duplicateOf(folder.newFile("photo.jpg")))
    }

    @Test
    fun takenNumbersAreSkipped() {
        val source = folder.newFile("photo.jpg")
        folder.newFile("photo (1).jpg")
        folder.newFile("photo (2).jpg")
        assertEquals("photo (3).jpg", duplicateOf(source))
    }

    @Test
    fun numberedSourceCountsOnFromItsNumber() {
        val source = folder.newFile("photo (7).jpg")
        assertEquals("photo (8).jpg", duplicateOf(source))
        folder.newFile("photo (8).jpg")
        assertEquals("photo (9).jpg", duplicateOf(source))
    }

    @Test
    fun doubleExtensionStaysTogether() {
        assertEquals("backup (1).tar.gz", duplicateOf(folder.newFile("backup.tar.gz")))
    }

    @Test
    fun folderNameIsNumberedWhole() {
        assertEquals("v1.2 (1)", duplicateOf(folder.newFolder("v1.2")))
    }

    @Test
    fun fileWithoutExtension() {
        assertEquals("README (1)", duplicateOf(folder.newFile("README")))
    }

    @Test
    fun parenthesesWithoutSpaceOrNameAreNotACount() {
        assertEquals("x(3) (1).txt", duplicateOf(folder.newFile("x(3).txt")))
        assertEquals("(3) (1).txt", duplicateOf(folder.newFile("(3).txt")))
        assertEquals("a (x) (1).txt", duplicateOf(folder.newFile("a (x).txt")))
    }

    @Test
    fun danglingSymlinkOccupiesItsName() {
        val source = folder.newFile("photo.jpg")
        Files.createSymbolicLink(File(folder.root, "photo (1).jpg").toPath(), File(folder.root, "gone").toPath())
        assertEquals("photo (2).jpg", duplicateOf(source))
    }

    @Test
    fun linkToAFolderIsNumberedLikeAFolder() {
        val target = folder.newFolder("album.v2")
        val link = File(folder.root, "link.d")
        Files.createSymbolicLink(link.toPath(), target.toPath())
        assertEquals("link.d (1)", duplicateOf(link))
    }

    @Test
    fun resultIsAlwaysFree() {
        val source = folder.newFile("a.txt")
        repeat(5) {
            val name = duplicateOf(source)
            val duplicate = File(folder.root, name)
            assertTrue(duplicate.createNewFile())
        }
        assertEquals("a (6).txt", duplicateOf(source))
    }

    @Test
    fun dotFileStaysHidden() {
        val source = folder.newFile(".bashrc")
        assertEquals(".bashrc (1)", duplicateOf(source))
        folder.newFile(".bashrc (1)")
        assertEquals(".bashrc (2)", duplicateOf(source))
        assertEquals(".config (1).json", duplicateOf(folder.newFile(".config.json")))
    }
}
