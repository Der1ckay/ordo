/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.sftp.client

import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import kotlin.concurrent.thread
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ClientTimeoutTest {
    private class TestPath(override val authority: Authority) : Client.Path {
        override val remotePath: String = "/"
        override fun resolve(other: String): Client.Path = this
    }

    private fun useAuthentication(authentication: Authentication) {
        Client.authenticator = object : Authenticator {
            override fun getAuthentication(authority: Authority) = authentication
        }
    }

    @Test
    fun idleSessionsStayOpenAndDeadOnesAreNoticed() {
        val open = File("src/main/java/me/zhanghai/android/files/provider/sftp/client/Client.kt")
            .readText()
            .substringAfter("val sshClient = SSHClient(")
            .substringBefore("sshClient.auth(")
        assertTrue(open.contains("connectTimeout = CONNECT_TIMEOUT_MILLIS"))
        assertTrue(open.contains("KeepAliveProvider.KEEP_ALIVE"))
        assertTrue(open.contains("keepAliveInterval = KEEP_ALIVE_INTERVAL_SECONDS"))
        // Session reads have no socket timeout once connected; keep-alive notices a dead connection.
        assertTrue(open.contains("sshClient.socket.soTimeout = 0"))
    }

    /** A server that accepts but never greets must not hold every SFTP server's lock forever. */
    @Test(timeout = 60_000)
    fun aSilentServerFailsTheConnection() {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            val accepted = mutableListOf<Socket>()
            val acceptor = thread { runCatching { accepted += server.accept() } }
            useAuthentication(PasswordAuthentication("password"))
            val path = TestPath(Authority("127.0.0.1", server.localPort, "user"))
            val start = System.nanoTime()
            assertThrows(ClientException::class.java) { Client.lstat(path) }
            assertTrue((System.nanoTime() - start) / 1_000_000 < 45_000)
            acceptor.join(1_000)
            accepted.forEach { it.close() }
        }
    }

    /** An unreadable key fails before any connection is opened, wrapped like other client errors. */
    @Test(timeout = 10_000)
    fun anUnreadableKeyFailsWithoutConnecting() {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            server.soTimeout = 500
            useAuthentication(PublicKeyAuthentication("not a key", null))
            val path = TestPath(Authority("127.0.0.1", server.localPort, "keyuser"))
            assertThrows(ClientException::class.java) { Client.lstat(path) }
            assertThrows(SocketTimeoutException::class.java) { server.accept() }
        }
    }
}
