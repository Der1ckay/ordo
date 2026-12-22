/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import java8.nio.file.Paths
import java8.nio.file.attribute.BasicFileAttributes
import java8.nio.file.attribute.FileTime
import java.text.Collator
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.provider.archive.archiveFile
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.player.installTestFileSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FileItemExtensionsTest {
    init {
        installTestFileSystem()
    }

    @Test
    fun namesAndExtensionsHandleFilesAndDirectories() {
        val archive = file("/downloads/backup.tar.gz", MimeType.GENERIC)
        assertEquals("backup.tar.gz", archive.name)
        assertEquals("backup", archive.baseName)
        assertEquals("tar.gz", archive.extension)
        assertFalse(archive.isListable)
        assertSame(archive.path, archive.listablePath)

        val directory = file("/downloads/.config", MimeType.DIRECTORY, isDirectory = true)
        assertEquals(".config", directory.baseName)
        assertEquals("", directory.extension)
        assertTrue(directory.isListable)
        assertSame(directory.path, directory.listablePath)
    }

    @Test
    fun supportedArchiveFilesHaveListableArchiveRoots() {
        val archive = file("/downloads/backup.zip", MimeType("application/zip"))

        assertTrue(archive.isArchiveFile)
        assertTrue(archive.isListable)
        val root = archive.listablePath
        assertTrue(root.isArchivePath)
        assertEquals(archive.path, root.archiveFile)

        val unsupported = file("/downloads/backup.zip", MimeType.GENERIC)
        assertFalse(unsupported.isArchiveFile)
        assertSame(unsupported.path, unsupported.listablePath)
    }

    @Test
    fun dummyArchiveRootIsAListableDirectoryWithoutFileMetadata() {
        val archive = file("/downloads/backup.zip", MimeType("application/zip"))

        val root = archive.createDummyArchiveRoot()

        assertTrue(root.path.isArchivePath)
        assertTrue(root.attributes.isDirectory)
        assertEquals(MimeType.DIRECTORY, root.mimeType)
        assertTrue(root.isListable)
    }

    @Test
    fun appDirectoryPackageNameRequiresADirectoryAndValidPackageName() {
        assertEquals(
            "com.example.MyApp",
            file("/Android/data/com.example.MyApp", MimeType.DIRECTORY, isDirectory = true)
                .appDirectoryPackageName
        )
        assertEquals(
            "com.example.MyApp",
            file("/Android/data/com.example.MyApp-QWxwaA==", MimeType.DIRECTORY, isDirectory = true)
                .appDirectoryPackageName
        )
        assertNull(
            file("/Android/data/com.example.1bad", MimeType.DIRECTORY, isDirectory = true)
                .appDirectoryPackageName
        )
        assertNull(file("/Android/data/com.example.MyApp", MimeType.GENERIC).appDirectoryPackageName)
    }

    @Test
    fun imageMimeTypesSupportThumbnailsAndGenericFilesDoNot() {
        assertTrue(file("/pictures/photo.gif", MimeType.IMAGE_GIF).supportsThumbnail)
        assertFalse(file("/documents/readme.bin", MimeType.GENERIC).supportsThumbnail)
    }

    private fun file(
        path: String,
        mimeType: MimeType,
        isDirectory: Boolean = false
    ): FileItem {
        val parsedPath = Paths.get(path)
        val attributes = object : BasicFileAttributes {
            override fun lastModifiedTime() = FileTime.fromMillis(0)
            override fun lastAccessTime() = lastModifiedTime()
            override fun creationTime() = lastModifiedTime()
            override fun isRegularFile() = !isDirectory
            override fun isDirectory() = isDirectory
            override fun isSymbolicLink() = false
            override fun isOther() = false
            override fun size() = 1L
            override fun fileKey(): Any? = null
        }
        return FileItem(
            parsedPath,
            Collator.getInstance().getCollationKeyForFileName(parsedPath.fileName.toString()),
            attributes,
            null,
            null,
            false,
            mimeType
        )
    }
}
