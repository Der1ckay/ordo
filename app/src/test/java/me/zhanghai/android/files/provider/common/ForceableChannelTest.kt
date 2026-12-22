/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.io.ByteArrayInputStream
import java.nio.channels.Channel
import java.nio.channels.Channels
import org.junit.Assert.*
import org.junit.Test

class ForceableChannelTest {
    private class RecordingChannel : Channel, ForceableChannel {
        var forced: Boolean? = null
        private var open = true
        override fun force(metaData: Boolean) { forced = metaData }
        override fun isOpen() = open
        override fun close() { open = false }
    }

    @Test fun forceableChannelIsDetectedAndReceivesForce() {
        val channel: Channel = RecordingChannel()
        assertTrue(channel.isForceable)
        channel.force(false)
        assertEquals(false, (channel as RecordingChannel).forced)
    }

    @Test fun ordinaryChannelIsRejected() {
        val channel: Channel = Channels.newChannel(ByteArrayInputStream(byteArrayOf()))
        assertFalse(channel.isForceable)
        assertThrows(UnsupportedOperationException::class.java) { channel.force(true) }
    }
}
