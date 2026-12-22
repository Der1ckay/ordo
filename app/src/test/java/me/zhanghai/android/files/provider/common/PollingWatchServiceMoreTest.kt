/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.util.concurrent.TimeUnit
import java8.nio.file.ClosedWatchServiceException
import java8.nio.file.StandardWatchEventKinds
import java8.nio.file.WatchEvent
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PollingWatchServiceMoreTest {
    @get:Rule val folder = TemporaryFolder()

    @Test(timeout = 10_000) fun repeatedRegistrationReturnsOneKeyAndCancelInvalidatesIt() {
        val service = PollingWatchService()
        try {
            val directory = JvmTestFileSystems.path(folder.newFolder("watched"))
            val key = service.register(
                directory, arrayOf(StandardWatchEventKinds.ENTRY_CREATE)
            )
            assertSame(
                key,
                service.register(directory, arrayOf(StandardWatchEventKinds.ENTRY_DELETE))
            )
            assertTrue(key.isValid)

            key.cancel()

            assertFalse(key.isValid)
            assertFalse(key.reset())
            assertNull(service.poll())
        } finally {
            service.close()
        }
    }

    @Test fun pollingQueueSupportsPollTimedPollTakeAndEventCoalescing() {
        val service = PollingWatchService()
        try {
            val directory = JvmTestFileSystems.path(folder.newFolder("watched"))
            val key = service.register(
                directory, arrayOf(StandardWatchEventKinds.ENTRY_CREATE)
            )
            assertNull(service.poll(1, TimeUnit.MILLISECONDS))
            val child = directory.resolve("child")
            key.addEvent(StandardWatchEventKinds.ENTRY_CREATE, child)
            key.addEvent(StandardWatchEventKinds.ENTRY_CREATE, child)

            assertSame(key, service.take())
            val event = key.pollEvents().single()
            assertSame(StandardWatchEventKinds.ENTRY_CREATE, event.kind())
            assertEquals(child, event.context())
            assertEquals(2, event.count())
            assertTrue(key.reset())
            assertNull(service.poll())
        } finally {
            service.close()
        }
    }

    @Test fun unsupportedRegistrationInputsAreRejectedAndOverflowKindIsAccepted() {
        val service = PollingWatchService()
        try {
            val directory = JvmTestFileSystems.path(folder.newFolder("watched"))
            val unknownKind = object : WatchEvent.Kind<Any> {
                override fun name(): String = "UNKNOWN"
                override fun type(): Class<Any> = Any::class.java
            }
            val modifier = object : WatchEvent.Modifier {
                override fun name(): String = "CUSTOM"
            }
            assertThrows(UnsupportedOperationException::class.java) {
                service.register(directory, arrayOf(unknownKind))
            }
            assertThrows(UnsupportedOperationException::class.java) {
                service.register(
                    directory, arrayOf(StandardWatchEventKinds.ENTRY_CREATE), modifier
                )
            }
            val key = service.register(directory, arrayOf(StandardWatchEventKinds.OVERFLOW))
            assertTrue(key.isValid)
        } finally {
            service.close()
        }
    }

    @Test fun closeStopsPollersInvalidatesKeysAndClosesEveryQueueOperation() {
        val service = PollingWatchService()
        val directory = JvmTestFileSystems.path(folder.newFolder("watched"))
        val key = service.register(
            directory, arrayOf(StandardWatchEventKinds.ENTRY_CREATE)
        )

        service.close()
        service.close()

        assertFalse(key.isValid)
        assertThrows(ClosedWatchServiceException::class.java) { service.poll() }
        assertThrows(ClosedWatchServiceException::class.java) {
            service.poll(1, TimeUnit.MILLISECONDS)
        }
        assertThrows(ClosedWatchServiceException::class.java) { service.take() }
    }
}
