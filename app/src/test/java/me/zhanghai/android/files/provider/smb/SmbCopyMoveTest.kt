/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.smb

import com.hierynomus.msdtyp.FileTime
import com.hierynomus.mserref.NtStatus
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2MessageCommandCode
import com.hierynomus.mssmb2.SMBApiException
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.runs
import io.mockk.unmockkAll
import io.mockk.verify
import me.zhanghai.android.files.provider.common.CopyOptions
import me.zhanghai.android.files.provider.common.ForeignCopyMove
import me.zhanghai.android.files.provider.smb.client.Client
import me.zhanghai.android.files.provider.smb.client.ClientException
import me.zhanghai.android.files.provider.smb.client.FileInformation
import me.zhanghai.android.files.provider.smb.client.SymbolicLinkReparseData
import org.junit.After
import org.junit.Before
import org.junit.Test

class SmbCopyMoveTest {
    private val source = mockk<SmbPath>(relaxed = true)
    private val target = mockk<SmbPath>(relaxed = true)
    private val replace = CopyOptions(true, false, false, true, 0, null)

    private fun information(attributes: FileAttributes, id: Long) =
        FileInformation(FileTime(0), FileTime(0), FileTime(0), FileTime(0), 3, attributes.value, id)

    private fun error(status: NtStatus) =
        ClientException(SMBApiException(status.value, SMB2MessageCommandCode.SMB2_CREATE, null))

    @Before
    fun setUp() {
        mockkObject(Client, ForeignCopyMove)
        every { Client.delete(any()) } just runs
        every { Client.setFileInformation(any(), any(), any()) } just runs
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    /** The link appeared after the check: once it is replaced, the copy has succeeded. */
    @Test(timeout = 10_000)
    fun replacingALinkThatAppearedMeanwhileSucceeds() {
        val link = SymbolicLinkReparseData("destination", "destination", true)
        every { Client.getPathInformation(source, true) } returns
            information(FileAttributes.FILE_ATTRIBUTE_REPARSE_POINT, 1)
        every { Client.getPathInformation(target, true) } throws
            error(NtStatus.STATUS_OBJECT_NAME_NOT_FOUND)
        every { Client.readSymbolicLink(source) } returns link
        var calls = 0
        every { Client.createSymbolicLink(target, link, any()) } answers {
            if (calls++ == 0) throw error(NtStatus.STATUS_OBJECT_NAME_COLLISION)
        }
        SmbCopyMove.copy(source, target, replace)
        verify(exactly = 2) { Client.createSymbolicLink(target, link, any()) }
    }

    @Test(timeout = 10_000)
    fun moveOverAFileDoesNotDeleteItFirst() {
        every { Client.getPathInformation(source, true) } returns
            information(FileAttributes.FILE_ATTRIBUTE_NORMAL, 1)
        every { Client.getPathInformation(target, true) } returns
            information(FileAttributes.FILE_ATTRIBUTE_NORMAL, 2)
        every { ForeignCopyMove.moveReplacing(source, target, 3, replace) } just runs
        SmbCopyMove.move(source, target, replace)
        verify { ForeignCopyMove.moveReplacing(source, target, 3, replace) }
        verify(exactly = 0) { Client.delete(target) }
    }

    @Test(timeout = 10_000)
    fun copyOverAFileDoesNotDeleteItFirst() {
        every { Client.getPathInformation(source, true) } returns
            information(FileAttributes.FILE_ATTRIBUTE_NORMAL, 1)
        every { Client.getPathInformation(target, true) } returns
            information(FileAttributes.FILE_ATTRIBUTE_NORMAL, 2)
        every { ForeignCopyMove.copyReplacing(target, replace, any()) } just runs
        SmbCopyMove.copy(source, target, replace)
        verify { ForeignCopyMove.copyReplacing(target, replace, any()) }
        verify(exactly = 0) { Client.delete(target) }
    }
}
