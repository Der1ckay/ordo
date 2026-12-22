/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import java.io.File
import java.nio.file.Files
import java8.nio.file.Path
import me.zhanghai.android.files.provider.common.newOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The text editor's save of a local file: through a temporary file, but never at the cost of a link or a name. */
class WriteLocalReplacingTest : FileJobTestBase() {
    private fun save(file: File, text: String) =
        writeLocalReplacing(file.path()) { path: Path -> path.newOutputStream().use { it.write(text.toByteArray()) } }

    private fun leftovers(dir: File) = dir.list()!!.filter { it.startsWith(".ordo-") }

    @Test(timeout = 60_000)
    fun replacesTheFileAndLeavesNoTemporaryFile() {
        val target = file("a.txt", "old")
        save(target, "new")
        assertEquals("new", target.readText())
        assertEquals(emptyList<String>(), leftovers(folder.root))
    }

    @Test(timeout = 60_000)
    fun aLinkStaysALinkAndItsTargetGetsTheText() {
        val real = file("real/b.txt", "old")
        val link = File(folder.root, "a.txt")
        Files.createSymbolicLink(link.toPath(), File("real/b.txt").toPath())

        save(link, "new")

        assertTrue(Files.isSymbolicLink(link.toPath()))
        assertEquals("new", real.readText())
        assertEquals(emptyList<String>(), leftovers(folder.root) + leftovers(real.parentFile!!))
    }

    @Test(timeout = 60_000)
    fun aNameNearTheLimitStillSaves() {
        val target = file("n".repeat(250) + ".txt", "old")
        save(target, "new")
        assertEquals("new", target.readText())
    }

    @Test(timeout = 60_000)
    fun aWritableFileInAReadOnlyFolderIsWrittenInPlace() {
        val dir = dir("locked")
        val target = file("a.txt", "old", dir)
        dir.setWritable(false)
        assumeLocked(runCatching { File(dir, "probe").createNewFile() }.getOrDefault(false))

        save(target, "new")

        assertEquals("new", target.readText())
    }
}
