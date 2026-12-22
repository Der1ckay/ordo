/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import java.io.File
import java.nio.file.Files
import java8.nio.file.Path
import java8.nio.file.Paths
import me.zhanghai.android.files.player.installTestFileSystem
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Zip slip: an extracted entry may only land inside the folder it is extracted to. */
class ExtractEscapeTest {
    init {
        installTestFileSystem()
    }

    @get:Rule
    val folder = TemporaryFolder()

    private val job = CopyFileJob(emptyList(), Paths.get("/"))

    private fun escapes(entry: String, root: File): Boolean {
        val rootPath: Path = Paths.get(root.path)
        return with(job) { rootPath.resolve(entry).escapes(rootPath) }
    }

    @Test
    fun entriesInsideTheTargetStay() {
        val root = folder.newFolder("out")
        assertFalse(escapes("a.txt", root))
        assertFalse(escapes("sub/deeper/a.txt", root))
        assertFalse(with(job) { Paths.get(root.path).escapes(Paths.get(root.path)) })
    }

    @Test
    fun dotDotLeavesTheTarget() {
        val root = folder.newFolder("out")
        File(root, "sub").mkdir()
        assertTrue(escapes("../evil.txt", root))
        assertTrue(escapes("sub/../../evil.txt", root))
        assertFalse(escapes("sub/../fine.txt", root))
    }

    @Test
    fun symlinkFromTheArchivePointingOutsideIsCaught() {
        val root = folder.newFolder("out")
        val outside = folder.newFolder("outside")
        Files.createSymbolicLink(File(root, "link").toPath(), outside.toPath())
        assertTrue(escapes("link/evil.txt", root))
        assertTrue(escapes("link/sub/evil.txt", root))
        assertFalse(File(outside, "evil.txt").exists())
    }

    @Test
    fun symlinkStayingInsideIsAllowed() {
        val root = folder.newFolder("out")
        val inside = File(root, "real").apply { mkdir() }
        Files.createSymbolicLink(File(root, "link").toPath(), inside.toPath())
        assertFalse(escapes("link/a.txt", root))
    }

    @Test
    fun siblingWithTheSameNamePrefixIsOutside() {
        val root = folder.newFolder("out")
        val sibling = folder.newFolder("out-evil")
        Files.createSymbolicLink(File(root, "link").toPath(), sibling.toPath())
        assertTrue(escapes("link/a.txt", root))
    }

    @Test
    fun targetNotCreatedYetBehindASymlinkedParent() {
        val real = folder.newFolder("real")
        val linkedParent = File(folder.root, "linked")
        Files.createSymbolicLink(linkedParent.toPath(), real.toPath())
        val root = File(linkedParent, "out")
        assertFalse(escapes("a.txt", root))
        assertTrue(escapes("../a.txt", root))
    }

    @Test
    fun nonLocalTargetsOnlyCheckTheNames() {
        val root = folder.newFolder("out")
        val outside = folder.newFolder("outside")
        Files.createSymbolicLink(File(root, "link").toPath(), outside.toPath())
        val rootPath = JvmTestFileSystem.path(root)
        assertTrue(with(job) { rootPath.resolve("../evil.txt").escapes(rootPath) })
        // Not a local path: links cannot be resolved here, and links from archives are not created on such
        // targets (CopyFileJob.copyRecursively).
        assertFalse(with(job) { rootPath.resolve("link/evil.txt").escapes(rootPath) })
    }

    @Test
    fun nonLocalTargetsRejectBackslashAndDriveNames() {
        val root = folder.newFolder("out")
        val rootPath = JvmTestFileSystem.path(root)
        fun escapesRemote(entry: String) = with(job) { rootPath.resolve(entry).escapes(rootPath) }
        // An SMB share reads "\" as a separator: these names would leave the target there.
        assertTrue(escapesRemote("..\\..\\pwned.txt"))
        assertTrue(escapesRemote("sub/..\\..\\pwned.txt"))
        assertTrue(escapesRemote("C:\\pwned.txt"))
        assertTrue(escapesRemote("sub/C:pwned.txt"))
        assertFalse(escapesRemote("sub/fine.txt"))
        assertFalse(escapesRemote("sub/10:30 notes.txt"))
        // On a local target "\" is an ordinary character in a name.
        assertFalse(escapes("a\\b.txt", root))
    }
}
