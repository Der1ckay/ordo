/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.smb

import me.zhanghai.android.files.provider.common.InvalidFileNameException
import me.zhanghai.android.files.provider.smb.client.Authority
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SmbPathTest {
    private val fileSystem = SmbFileSystem(
        SmbFileSystemProvider, Authority("nas", Authority.DEFAULT_PORT, "user", null)
    )

    @Test
    fun namesAreJoinedWithBackslashes() {
        val path = fileSystem.getPath("/share/folder/a.txt") as SmbPath
        assertEquals("share", path.sharePath!!.name)
        assertEquals("folder\\a.txt", path.sharePath!!.path)
    }

    @Test
    fun aNameWithABackslashCannotReachAnotherPath() {
        val path = fileSystem.getPath("/share/folder/..\\..\\pwned.txt") as SmbPath
        assertThrows(InvalidFileNameException::class.java) { path.sharePath }
    }
}
