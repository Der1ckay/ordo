/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.nio.file.Files as HostFiles
import java.nio.file.Paths as HostPaths
import java8.nio.file.AtomicMoveNotSupportedException
import java8.nio.file.DirectoryNotEmptyException
import java8.nio.file.FileSystemException
import java8.nio.file.LinkOption
import java8.nio.file.StandardCopyOption
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ForeignCopyMoveMoreTest {
    @get:Rule val folder = TemporaryFolder()

    private val sourceFileSystem = JvmTestFileSystems.newFileSystem()
    private val targetFileSystem = JvmTestFileSystems.newFileSystem()
    private fun source(file: java.io.File) = sourceFileSystem.getPath(file.absolutePath)
    private fun target(file: java.io.File) = targetFileSystem.getPath(file.absolutePath)

    @Test fun regularFileCannotReplaceDirectoryEvenWhenDirectoryIsEmpty() {
        val sourceFile = folder.newFile("source.bin").apply { writeText("data") }
        val targetDirectory = folder.newFolder("target-directory")

        val exception = assertThrows(FileSystemException::class.java) {
            source(sourceFile).copyTo(
                target(targetDirectory), StandardCopyOption.REPLACE_EXISTING
            )
        }

        assertTrue(exception.reason!!.contains("directory"))
        assertTrue(targetDirectory.isDirectory)
        assertEquals("data", sourceFile.readText())
    }

    @Test fun directoryReplacesEmptyDirectoryButNotNonEmptyDirectory() {
        val sourceDirectory = folder.newFolder("source-directory")
        val emptyTarget = folder.newFolder("empty-target")
        source(sourceDirectory).copyTo(
            target(emptyTarget), StandardCopyOption.REPLACE_EXISTING
        )
        assertTrue(emptyTarget.isDirectory)

        val nonEmptyTarget = folder.newFolder("non-empty-target")
        nonEmptyTarget.resolve("child").writeText("keep")
        assertThrows(DirectoryNotEmptyException::class.java) {
            source(sourceDirectory).copyTo(
                target(nonEmptyTarget), StandardCopyOption.REPLACE_EXISTING
            )
        }
        assertEquals("keep", nonEmptyTarget.resolve("child").readText())
    }

    @Test fun directoryCannotReplaceARegularFile() {
        val sourceDirectory = folder.newFolder("source-directory")
        val targetFile = folder.newFile("target-file").apply { writeText("keep") }

        assertThrows(FileSystemException::class.java) {
            source(sourceDirectory).copyTo(
                target(targetFile), StandardCopyOption.REPLACE_EXISTING
            )
        }

        assertEquals("keep", targetFile.readText())
    }

    @Test fun followingSymlinkCopiesTargetBytesInsteadOfTheLink() {
        val linkedFile = folder.newFile("linked.txt").apply { writeText("linked bytes") }
        val sourceLink = folder.root.resolve("source-link")
        HostFiles.createSymbolicLink(sourceLink.toPath(), HostPaths.get(linkedFile.name))
        val copiedFile = folder.root.resolve("copied.txt")

        source(sourceLink).copyTo(target(copiedFile))

        assertFalse(HostFiles.isSymbolicLink(copiedFile.toPath()))
        assertEquals("linked bytes", copiedFile.readText())
    }

    @Test fun replacingWithSymlinkPreservesRelativeTarget() {
        folder.newFile("linked.txt")
        val sourceLink = folder.root.resolve("source-link")
        HostFiles.createSymbolicLink(sourceLink.toPath(), HostPaths.get("linked.txt"))
        val targetFile = folder.newFile("target.txt").apply { writeText("old") }

        source(sourceLink).copyTo(
            target(targetFile), StandardCopyOption.REPLACE_EXISTING, LinkOption.NOFOLLOW_LINKS
        )

        assertTrue(HostFiles.isSymbolicLink(targetFile.toPath()))
        assertEquals("linked.txt", HostFiles.readSymbolicLink(targetFile.toPath()).toString())
    }

    @Test fun atomicForeignCopyAndMoveAreRejectedByTheirDocumentedExceptions() {
        val copySource = folder.newFile("copy-source").apply { writeText("copy") }
        val copyTarget = folder.root.resolve("copy-target")
        assertThrows(UnsupportedOperationException::class.java) {
            source(copySource).copyTo(target(copyTarget), StandardCopyOption.ATOMIC_MOVE)
        }
        assertFalse(copyTarget.exists())

        val moveSource = folder.newFile("move-source").apply { writeText("move") }
        val moveTarget = folder.root.resolve("move-target")
        assertThrows(AtomicMoveNotSupportedException::class.java) {
            source(moveSource).moveTo(target(moveTarget), StandardCopyOption.ATOMIC_MOVE)
        }
        assertTrue(moveSource.exists())
        assertFalse(moveTarget.exists())
    }

    @Test fun movingDirectoryCopiesAttributesReportsProgressAndDeletesSource() {
        val sourceDirectory = folder.newFolder("move-directory").apply {
            setLastModified(1_600_000_000_000L)
        }
        val targetDirectory = folder.root.resolve("moved-directory")
        val expectedSize = source(sourceDirectory).size(LinkOption.NOFOLLOW_LINKS)
        val progress = mutableListOf<Long>()

        source(sourceDirectory).moveTo(
            target(targetDirectory), StandardCopyOption.COPY_ATTRIBUTES,
            ProgressCopyOption(0) { progress += it }
        )

        assertFalse(sourceDirectory.exists())
        assertTrue(targetDirectory.isDirectory)
        assertEquals(listOf(expectedSize), progress)
        assertEquals(1_600_000_000_000L, targetDirectory.lastModified())
    }

    @Test fun moveKeepsSourceAndRemovesCopyWhenSourceCannotBeDeleted() {
        val lockedDirectory = folder.newFolder("locked")
        val sourceFile = lockedDirectory.resolve("source.txt").apply { writeText("data") }
        val targetFile = folder.root.resolve("moved.txt")
        lockedDirectory.setWritable(false)
        try {
            // Root ignores directory permissions, so the delete would not fail.
            Assume.assumeFalse(lockedDirectory.canWrite())
            assertThrows(java8.nio.file.AccessDeniedException::class.java) {
                source(sourceFile).moveTo(target(targetFile))
            }
            assertEquals("data", sourceFile.readText())
            assertFalse(targetFile.exists())
        } finally {
            lockedDirectory.setWritable(true)
        }
    }
}
