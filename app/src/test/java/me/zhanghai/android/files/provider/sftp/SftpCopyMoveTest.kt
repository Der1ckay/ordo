/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.sftp

import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.runs
import io.mockk.unmockkAll
import io.mockk.verify
import me.zhanghai.android.files.provider.common.CopyOptions
import me.zhanghai.android.files.provider.common.ForeignCopyMove
import me.zhanghai.android.files.provider.sftp.client.Client
import me.zhanghai.android.files.provider.sftp.client.ClientException
import net.schmizz.sshj.sftp.FileAttributes
import net.schmizz.sshj.sftp.FileMode
import net.schmizz.sshj.sftp.Response
import net.schmizz.sshj.sftp.SFTPException
import org.junit.After
import org.junit.Before
import org.junit.Test

class SftpCopyMoveTest {
    private val source = mockk<SftpPath>(relaxed = true)
    private val target = mockk<SftpPath>(relaxed = true)
    private val replace = CopyOptions(true, false, false, true, 0, null)

    private fun attributes(type: FileMode.Type) =
        FileAttributes.Builder().withType(type).withPermissions(0x1a4).build()

    private fun error(code: Response.StatusCode) = ClientException(SFTPException(code, code.name))

    @Before
    fun setUp() {
        mockkObject(Client, ForeignCopyMove)
        every { Client.remove(any()) } just runs
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    /** The link appeared after the check: once it is replaced, the copy has succeeded. */
    @Test(timeout = 10_000)
    fun replacingALinkThatAppearedMeanwhileSucceeds() {
        every { Client.lstat(source) } returns attributes(FileMode.Type.SYMLINK)
        every { Client.lstat(target) } throws error(Response.StatusCode.NO_SUCH_FILE)
        every { Client.readlink(source) } returns "destination"
        var calls = 0
        every { Client.symlink(target, "destination") } answers {
            if (calls++ == 0) throw error(Response.StatusCode.FILE_ALREADY_EXISTS)
        }
        SftpCopyMove.copy(source, target, replace)
        verify(exactly = 2) { Client.symlink(target, "destination") }
    }

    @Test(timeout = 10_000)
    fun replacingAFileGoesThroughAPartFile() {
        every { Client.lstat(source) } returns attributes(FileMode.Type.REGULAR)
        every { Client.lstat(target) } returns attributes(FileMode.Type.REGULAR)
        every { ForeignCopyMove.copyReplacing(target, replace, any()) } just runs
        SftpCopyMove.copy(source, target, replace)
        verify { ForeignCopyMove.copyReplacing(target, replace, any()) }
        verify(exactly = 0) { Client.remove(target) }
    }

    @Test(timeout = 10_000)
    fun moveOverAFileDoesNotDeleteItFirst() {
        every { Client.lstat(source) } returns attributes(FileMode.Type.REGULAR)
        every { Client.lstat(target) } returns attributes(FileMode.Type.REGULAR)
        every { ForeignCopyMove.moveReplacing(source, target, any(), replace) } just runs
        SftpCopyMove.move(source, target, replace)
        verify { ForeignCopyMove.moveReplacing(source, target, any(), replace) }
        verify(exactly = 0) { Client.remove(target) }
        verify(exactly = 0) { Client.rename(any(), any()) }
    }
}
