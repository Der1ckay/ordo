/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.nio.charset.StandardCharsets
import java8.nio.file.FileAlreadyExistsException
import java8.nio.file.LinkOption
import java8.nio.file.StandardCopyOption
import java8.nio.file.StandardOpenOption
import java8.nio.file.attribute.BasicFileAttributes
import java8.nio.file.attribute.FileTime
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PathExtensionsTest {
    @get:Rule val folder = TemporaryFolder()
    private fun path(name: String) = JvmTestFileSystems.path(folder.root.resolve(name))

    @Test fun directoriesFilesStreamsAndAttributesRoundTrip() {
        path("one").createDirectories()
        val directory = path("one/two").createDirectories()
        assertTrue(directory.exists())
        assertTrue(directory.isDirectory())
        val file = directory.resolve("data.txt").createFile()
        val bytes = "hello, Ordo".toByteArray()
        file.newOutputStream(StandardOpenOption.TRUNCATE_EXISTING).use { it.write(bytes) }
        assertArrayEquals(bytes, file.newInputStream().use { it.readBytes() })
        assertArrayEquals(bytes, file.readAllBytes())
        assertEquals(bytes.size.toLong(), file.size())
        assertTrue(file.isRegularFile())
        assertEquals(bytes.size.toLong(), file.readAttributes(BasicFileAttributes::class.java).size())
        assertTrue(file.isReadable)
        assertTrue(file.isWritable)
        assertFalse(file.isHidden)
    }

    @Test fun createDirectoriesCreatesEveryMissingLevel() {
        val directory = path("a/b/c").createDirectories()
        assertTrue(directory.isDirectory())
        assertTrue(folder.root.resolve("a/b/c").isDirectory)
    }

    @Test fun bufferedTextDirectoryListingCopyMoveAndDeleteWork() {
        val directory = path("listing").createDirectory()
        val source = directory.resolve("source.txt")
        source.newBufferedWriter(StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW).use { it.write("line") }
        assertEquals("line", source.newBufferedReader(StandardCharsets.UTF_8).use { it.readLine() })
        val names = directory.newDirectoryStream().use { stream -> stream.map { it.fileName.toString() } }
        assertEquals(listOf("source.txt"), names)
        val copied = directory.resolve("copied.txt")
        source.copyTo(copied)
        assertEquals("line", String(copied.readAllBytes()))
        assertThrows(FileAlreadyExistsException::class.java) { source.copyTo(copied) }
        val moved = directory.resolve("moved.txt")
        copied.moveTo(moved, StandardCopyOption.REPLACE_EXISTING)
        assertFalse(copied.exists())
        assertTrue(moved.exists())
        moved.delete()
        moved.deleteIfExists()
        assertFalse(moved.exists())
    }

    @Test fun lastModifiedTimeAndSameFileAreExposed() {
        val file = path("time.txt").createFile()
        val time = FileTime.fromMillis(1_600_000_000_000L)
        file.setLastModifiedTime(time)
        assertEquals(time.toMillis(), file.getLastModifiedTime().toMillis())
        assertTrue(file.isSameFile(file))
        assertFalse(file.isDirectory(LinkOption.NOFOLLOW_LINKS))
    }

    @Test fun symbolicLinkByteStringPreservesRelativeTarget() {
        val target = path("target.txt").createFile()
        val link = path("link.txt").createSymbolicLink("target.txt".toByteString())
        assertEquals("target.txt".toByteString(), link.readSymbolicLinkByteString())
        assertTrue(link.exists(LinkOption.NOFOLLOW_LINKS))
        assertTrue(link.isSameFile(target))
    }

    @Test fun resolveForeignCopiesSegmentsAcrossProviders() {
        val otherFileSystem = JvmTestFileSystems.newFileSystem()
        val base = path("base")
        val relative = otherFileSystem.getPath("a/b")
        assertEquals(base.resolve("a/b").toString(), base.resolveForeign(relative).toString())
        val absolute = otherFileSystem.getPath(folder.root.absolutePath)
        assertSame(absolute, path("base").resolveForeign(absolute))
    }
}
