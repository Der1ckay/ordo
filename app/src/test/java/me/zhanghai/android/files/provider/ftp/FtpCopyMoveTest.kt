/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.ftp

import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.runs
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.OutputStream
import me.zhanghai.android.files.provider.common.CopyOptions
import me.zhanghai.android.files.provider.common.ForeignCopyMove
import me.zhanghai.android.files.provider.ftp.client.Client
import org.apache.commons.net.ftp.FTPFile
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

/** Replace on FTP keeps the old file until the new one is complete. */
class FtpCopyMoveTest {
    private val source = mockk<FtpPath>(relaxed = true)
    private val target = mockk<FtpPath>(relaxed = true)
    private val part = mockk<FtpPath>(relaxed = true)
    private val replace = CopyOptions(true, false, false, true, 0, null)

    private fun file() = FTPFile().apply { type = FTPFile.FILE_TYPE; size = 3 }

    @Before
    fun setUp() {
        mockkObject(Client, ForeignCopyMove)
        every { Client.listFile(source, any()) } returns file()
        every { Client.listFileOrNull(target, any()) } returns file()
        every { Client.listFileOrNull(part, any()) } returns null
        every { Client.delete(any(), any()) } just runs
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test(timeout = 10_000)
    fun copyWritesAPartFileAndNeverDeletesTheTargetFirst() {
        val copy = slot<(java8.nio.file.Path, CopyOptions) -> Unit>()
        every { ForeignCopyMove.copyReplacing(target, replace, capture(copy)) } just runs
        FtpCopyMove.copy(source, target, replace)
        verify(exactly = 0) { Client.delete(target, any()) }

        // The part file's upload fails on close: it is removed, and the error is reported.
        every { Client.retrieveFile(source) } returns ByteArrayInputStream(byteArrayOf(1, 2, 3))
        every { Client.storeFile(part) } returns object : OutputStream() {
            override fun write(b: Int) {}
            override fun close() = throw IOException("452 Insufficient storage")
        }
        assertThrows(IOException::class.java) {
            copy.captured(part, CopyOptions(false, false, false, true, 0, null))
        }
        verify { Client.delete(part, false) }
        verify(exactly = 0) { Client.delete(target, any()) }
    }

    @Test(timeout = 10_000)
    fun moveRenamesTheTargetAsideInsteadOfDeletingIt() {
        every { ForeignCopyMove.moveReplacing(source, target, 3, replace) } just runs
        FtpCopyMove.move(source, target, replace)
        verify { ForeignCopyMove.moveReplacing(source, target, 3, replace) }
        verify(exactly = 0) { Client.delete(target, any()) }
        verify(exactly = 0) { Client.renameFile(any(), any()) }
    }

    @Test(timeout = 10_000)
    fun aSymbolicLinkSourceLeavesTheTargetAlone() {
        every { Client.listFile(source, any()) } returns
            FTPFile().apply { type = FTPFile.SYMBOLIC_LINK_TYPE }
        val copy = slot<(java8.nio.file.Path, CopyOptions) -> Unit>()
        every { ForeignCopyMove.copyReplacing(target, replace, capture(copy)) } just runs
        FtpCopyMove.copy(source, target, replace)
        assertThrows(UnsupportedOperationException::class.java) {
            copy.captured(part, CopyOptions(false, false, false, true, 0, null))
        }
        verify(exactly = 0) { Client.delete(any(), any()) }
    }
}
