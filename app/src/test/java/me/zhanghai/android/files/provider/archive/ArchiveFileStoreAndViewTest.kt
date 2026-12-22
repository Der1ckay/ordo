/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.archive

import java8.nio.file.Paths
import java8.nio.file.attribute.BasicFileAttributeView
import java8.nio.file.attribute.FileAttributeView
import java8.nio.file.attribute.FileTime
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.provider.common.PosixFileAttributeView
import me.zhanghai.android.files.provider.common.PosixFileModeBit
import me.zhanghai.android.files.provider.common.PosixGroup
import me.zhanghai.android.files.provider.common.PosixUser
import me.zhanghai.android.files.provider.common.toByteString
import me.zhanghai.android.files.provider.linux.LinuxFileSystemProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArchiveFileStoreAndViewTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private lateinit var fileSystem: ArchiveFileSystem

    @Before
    fun setUp() {
        fileSystem = ArchiveFileSystemProvider.getOrNewFileSystem(
            Paths.get(temporary.newFile("store.zip").toURI())
        )
    }

    @After
    fun tearDown() {
        fileSystem.close()
    }

    @Test
    fun fileStoreExposesNonNativeReadOnlyProperties() {
        val store = ArchiveFileStore(fileSystem.archiveFile)
        store.refresh()
        assertEquals(fileSystem.archiveFile.toString(), store.name())
        assertTrue(store.isReadOnly)
        assertEquals(0L, store.usableSpace)
        assertEquals(0L, store.unallocatedSpace)
        assertTrue(store.supportsFileAttributeView(BasicFileAttributeView::class.java))
        assertTrue(store.supportsFileAttributeView(PosixFileAttributeView::class.java))
        assertFalse(store.supportsFileAttributeView(UnsupportedView::class.java))
        assertTrue(store.supportsFileAttributeView("basic"))
        assertTrue(store.supportsFileAttributeView("posix"))
        assertTrue(store.supportsFileAttributeView("archive"))
        assertFalse(store.supportsFileAttributeView("owner"))
        assertNull(store.getFileStoreAttributeView(java8.nio.file.attribute.FileStoreAttributeView::class.java))
        assertThrows(UnsupportedOperationException::class.java) { store.setReadOnly(false) }
        assertThrows(UnsupportedOperationException::class.java) { store.getAttribute("size") }
    }

    @Test
    fun attributeViewNameAndMutatorsArePure() {
        val view = ArchiveFileAttributeView(fileSystem.getPath("/entry"))
        assertEquals("archive", view.name())
        assertThrows(UnsupportedOperationException::class.java) {
            view.setTimes(FileTime.fromMillis(1), null, null)
        }
        assertThrows(UnsupportedOperationException::class.java) {
            view.setOwner(PosixUser(1, "user".toByteString()))
        }
        assertThrows(UnsupportedOperationException::class.java) {
            view.setGroup(PosixGroup(2, "group".toByteString()))
        }
        assertThrows(UnsupportedOperationException::class.java) {
            view.setMode(setOf(PosixFileModeBit.OWNER_READ))
        }
        assertThrows(UnsupportedOperationException::class.java) {
            view.setSeLinuxContext("context".toByteString())
        }
        assertThrows(UnsupportedOperationException::class.java) { view.restoreSeLinuxContext() }
    }

    private interface UnsupportedView : FileAttributeView

    companion object {
        @JvmStatic
        @BeforeClass
        fun installFileSystemProvider() {
            runCatching { FileSystemProvider.installDefaultProvider(LinuxFileSystemProvider) }
        }
    }
}
