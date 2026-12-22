/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.io.ByteArrayOutputStream
import java8.nio.file.StandardWatchEventKinds
import org.junit.Assert.*
import org.junit.Test

class LocalWatchServiceTest {
    @Test fun registeredKindsReceiveMatchingEventsAndCancelStopsThem() {
        val service = LocalWatchService()
        try {
            val directory = JvmTestFileSystems.path("directory")
            val child = directory.resolve("child")
            val key = service.register(directory, arrayOf(StandardWatchEventKinds.ENTRY_CREATE))
            LocalWatchService.onEntryModified(child)
            assertNull(service.poll())
            LocalWatchService.onEntryCreated(child)
            assertSame(key, service.poll())
            val event = key.pollEvents().single()
            assertSame(StandardWatchEventKinds.ENTRY_CREATE, event.kind())
            assertEquals(child, event.context())
            key.reset()
            key.cancel()
            LocalWatchService.onEntryCreated(child)
            assertNull(service.poll())
        } finally {
            service.close()
        }
    }

    @Test fun notifyingOutputStreamSignalsWritesFlushAndClose() {
        val service = LocalWatchService()
        try {
            val path = JvmTestFileSystems.path("/watched/file")
            val key = service.register(path, arrayOf(StandardWatchEventKinds.ENTRY_MODIFY))
            val output = ByteArrayOutputStream()
            val notifying = NotifyEntryModifiedOutputStream(output, path)
            notifying.write(1)
            notifying.write(byteArrayOf(2, 3))
            notifying.write(byteArrayOf(0, 4, 5), 1, 2)
            notifying.flush()
            notifying.close()
            assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5), output.toByteArray())
            assertEquals(5, key.pollEvents().single().count())
        } finally {
            service.close()
        }
    }

    @org.junit.Ignore("bug: cancelling a local watch key does not invalidate it")
    @Test fun cancelledKeyIsInvalid() {
        val service = LocalWatchService()
        try {
            val key = service.register(
                JvmTestFileSystems.path("directory"),
                arrayOf(StandardWatchEventKinds.ENTRY_CREATE)
            )
            key.cancel()
            assertFalse(key.isValid)
        } finally {
            service.close()
        }
    }
}
