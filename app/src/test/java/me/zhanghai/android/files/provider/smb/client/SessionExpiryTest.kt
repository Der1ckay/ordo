/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.smb.client

import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMB2MessageCommandCode
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.smbj.session.Session
import io.mockk.mockk
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** smbj does not sign in again after the server expires a session: Ordo drops it instead. */
class SessionExpiryTest {
    private val authority = Authority("nas", Authority.DEFAULT_PORT, "user", null)

    @Suppress("UNCHECKED_CAST")
    private val sessions = Client::class.java.getDeclaredField("sessions")
        .apply { isAccessible = true }.get(Client) as MutableMap<Authority, Session>

    @Suppress("UNCHECKED_CAST")
    private val currentAuthority = Client::class.java.getDeclaredField("currentAuthority")
        .apply { isAccessible = true }.get(Client) as ThreadLocal<Authority>

    private fun error(status: NtStatus) =
        ClientException(SMBApiException(status.value, SMB2MessageCommandCode.SMB2_CREATE, null))

    @After
    fun tearDown() {
        sessions.clear()
        currentAuthority.remove()
    }

    @Test(timeout = 10_000)
    fun anExpiredSessionIsDroppedAndClosed() {
        for (status in listOf(
            NtStatus.STATUS_NETWORK_SESSION_EXPIRED, NtStatus.STATUS_USER_SESSION_DELETED
        )) {
            val session = mockk<Session>(relaxed = true)
            sessions[authority] = session
            currentAuthority.set(authority)
            error(status)
            assertFalse(sessions.containsKey(authority))
            verify { session.close() }
        }
    }

    @Test(timeout = 10_000)
    fun otherErrorsKeepTheSession() {
        val session = mockk<Session>(relaxed = true)
        sessions[authority] = session
        currentAuthority.set(authority)
        error(NtStatus.STATUS_ACCESS_DENIED)
        assertTrue(sessions.containsKey(authority))
    }

    @Test(timeout = 10_000)
    fun disconnectClosesTheSession() {
        val session = mockk<Session>(relaxed = true)
        sessions[authority] = session
        Client.disconnect(authority)
        assertFalse(sessions.containsKey(authority))
        verify { session.close() }
    }
}
