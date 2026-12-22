/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ftpserver

import java.io.File
import java.nio.file.Files
import java8.nio.file.Paths
import me.zhanghai.android.files.player.installTestFileSystem
import org.apache.ftpserver.usermanager.impl.BaseUser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** FTP clients must stay inside the shared folder, also through links inside it. */
class ProviderFileSystemViewTest {
    init {
        installTestFileSystem()
    }

    @get:Rule
    val folder = TemporaryFolder()

    private fun view(home: File): ProviderFileSystemView =
        ProviderFileSystemView(BaseUser().apply {
            name = "test"
            homeDirectory = Paths.get(home.path).toUri().toString()
        })

    @Test(timeout = 10_000)
    fun filesInsideTheHomeAreReachable() {
        val home = folder.newFolder("home")
        File(home, "sub").mkdir()
        val view = view(home)
        assertEquals(File(home, "sub/a.txt").path, view.getFile("sub/a.txt").physicalFile.toString())
        assertEquals(File(home, "a.txt").path, view.getFile("/a.txt").physicalFile.toString())
        assertSame(view.homeDirectory, view.getFile("../outside.txt"))
    }

    @Test(timeout = 10_000)
    fun aLinkPointingOutsideLeadsBackToTheHome() {
        val home = folder.newFolder("home")
        val outside = folder.newFolder("outside")
        File(outside, "secret.txt").writeText("secret")
        Files.createSymbolicLink(File(home, "link").toPath(), outside.toPath())
        Files.createSymbolicLink(File(home, "sibling").toPath(), folder.newFolder("home-evil").toPath())
        val view = view(home)
        assertSame(view.homeDirectory, view.getFile("link"))
        assertSame(view.homeDirectory, view.getFile("link/secret.txt"))
        assertSame(view.homeDirectory, view.getFile("/link/new.txt"))
        assertSame(view.homeDirectory, view.getFile("sibling/a.txt"))
    }

    @Test(timeout = 10_000)
    fun aDanglingLinkCannotCreateAFileOutside() {
        val home = folder.newFolder("home")
        val outside = folder.newFolder("outside")
        Files.createSymbolicLink(File(home, "dangling").toPath(), File(outside, "new.txt").toPath())
        val view = view(home)
        assertSame(view.homeDirectory, view.getFile("dangling"))
    }

    @Test(timeout = 10_000)
    fun aLinkStayingInsideIsAllowed() {
        val home = folder.newFolder("home")
        val real = File(home, "real").apply { mkdir() }
        Files.createSymbolicLink(File(home, "link").toPath(), real.toPath())
        val view = view(home)
        assertNotSame(view.homeDirectory, view.getFile("link/a.txt"))
        assertEquals(File(home, "link/a.txt").path, view.getFile("link/a.txt").physicalFile.toString())
    }
}
