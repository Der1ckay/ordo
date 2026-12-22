/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.archive

import java8.nio.file.Paths
import java8.nio.file.WatchKey
import java8.nio.file.WatchService
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.provider.linux.LinuxFileSystemProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArchivePathTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private lateinit var fileSystem: ArchiveFileSystem

    @Before
    fun setUp() {
        val archiveFile = Paths.get(temporary.newFile("paths.zip").toURI())
        fileSystem = ArchiveFileSystemProvider.getOrNewFileSystem(archiveFile)
    }

    @After
    fun tearDown() {
        fileSystem.close()
    }

    @Test
    fun rootAndRelativePathsExposeTheirComponents() {
        val root = fileSystem.rootDirectory
        val path = fileSystem.getPath("/alpha/beta/gamma")
        val relative = fileSystem.getPath("alpha/beta")

        assertTrue(root.isAbsolute)
        assertSame(root, root.root)
        assertEquals(0, root.nameCount)
        assertNull(root.fileName)
        assertNull(root.parent)
        assertTrue(path.isAbsolute)
        assertSame(root, path.root)
        assertEquals("gamma", path.fileName.toString())
        assertEquals("/alpha/beta", path.parent.toString())
        assertFalse(relative.isAbsolute)
        assertNull(relative.root)
        assertEquals("/alpha/beta", relative.toAbsolutePath().toString())
        assertEquals(2, relative.nameCount)
        assertEquals("alpha", relative.getName(0).toString())
        assertEquals("beta", relative.getName(1).toString())
        assertEquals("alpha/beta", path.subpath(0, 2).toString())
    }

    @Test
    fun normalizationResolutionAndRelativizationFollowPathRules() {
        val base = fileSystem.getPath("/alpha/beta")
        assertEquals("/alpha/gamma", base.resolve("../gamma").normalize().toString())
        assertEquals("/absolute", base.resolve("/absolute").toString())
        assertEquals("/alpha/beta", base.resolve("").toString())
        assertEquals("../delta/file", base.relativize(fileSystem.getPath("/alpha/delta/file")).toString())
        assertEquals("", base.relativize(base).toString())
        assertTrue(base.startsWith(fileSystem.rootDirectory))
        assertTrue(base.startsWith("/alpha"))
        assertTrue(base.endsWith("beta"))
        assertFalse(base.endsWith("alpha"))
    }

    @Test
    fun uriRoundTripsWithoutArchiveIo() {
        val path = fileSystem.getPath("/folder/café name.txt")
        assertEquals(path, ArchiveFileSystemProvider.getPath(path.toUri()))
        assertEquals(fileSystem.archiveFile, path.archiveFile)
        assertSame(fileSystem.rootDirectory, fileSystem.archiveFile.createArchiveRootPath())
        path.archiveAddPassword("secret")
        path.archiveRefresh()
        assertTrue(path.isArchivePath)
        assertFalse(fileSystem.archiveFile.isArchivePath)
    }

    @Test
    fun unsupportedConversionsAndRegistrationFail() {
        val path = fileSystem.getPath("/entry")
        assertThrows(UnsupportedOperationException::class.java) { path.toRealPath() }
        assertThrows(UnsupportedOperationException::class.java) { path.toFile() }
        assertThrows(UnsupportedOperationException::class.java) {
            path.register(EmptyWatchService, emptyArray())
        }
    }

    @Test
    fun archivePathExtensionsRejectForeignPaths() {
        val foreign = fileSystem.archiveFile
        assertThrows(java8.nio.file.ProviderMismatchException::class.java) {
            foreign.archiveFile
        }
        assertThrows(java8.nio.file.ProviderMismatchException::class.java) {
            foreign.archiveAddPassword("secret")
        }
        assertThrows(java8.nio.file.ProviderMismatchException::class.java) {
            foreign.archiveRefresh()
        }
    }

    @Test
    fun normalizedArchiveEntryNamesCannotEscapeTheRoot() {
        val root = fileSystem.rootDirectory
        val hostileNames = listOf(
            "../../etc/passwd",
            "a/../../../b",
            "/abs/x",
            "./x",
            "x/./y/../z",
            "..",
            "../",
            "a/b/../../..",
            "a\\..\\..\\win.txt",
            "資料/δοκιμή/📄.txt",
            (1..5000).joinToString("/") { "segment$it" }
        )

        // ArchiveReader.readEntries performs this exact resolve-then-normalize sequence. The full
        // readEntries path requires libarchive and is covered only by device tests.
        for (name in hostileNames) {
            val result = root.resolve(fileSystem.getPath(name)).normalize()
            val relative = root.relativize(result)
            assertTrue("$name produced a relative result", result.isAbsolute)
            assertTrue("$name escaped the archive root", result.startsWith(root))
            assertFalse(result.names.any { it.toString() == ".." })
            assertFalse(relative.names.any { it.toString() == ".." })
        }
    }

    companion object {
        private object EmptyWatchService : WatchService {
            override fun close() = Unit

            override fun poll(): WatchKey? = null

            override fun poll(timeout: Long, unit: java.util.concurrent.TimeUnit): WatchKey? = null

            override fun take(): WatchKey = throw InterruptedException()
        }

        @JvmStatic
        @BeforeClass
        fun installFileSystemProvider() {
            runCatching { FileSystemProvider.installDefaultProvider(LinuxFileSystemProvider) }
        }
    }
}
