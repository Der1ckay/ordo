/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.ClosedWatchServiceException
import java8.nio.file.Path
import java8.nio.file.StandardWatchEventKinds
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class AbstractWatchServiceTest {
    private class Service : AbstractWatchService<Key>() {
        var closeCount = 0
        override fun cancel(key: Key) = key.setInvalid()
        override fun onClose() { closeCount++ }
    }
    private class Key(service: Service, path: Path) : AbstractWatchKey<Key, Path>(service, path)

    @Test fun eventsSignalCoalescePollAndReset() {
        val service = Service()
        val path = JvmTestFileSystems.path("watched")
        val key = Key(service, path)
        key.addEvent(StandardWatchEventKinds.ENTRY_CREATE, path)
        key.addEvent(StandardWatchEventKinds.ENTRY_CREATE, path)
        assertSame(key, service.poll())
        val events = key.pollEvents()
        assertEquals(1, events.size)
        assertEquals(2, events.single().count())
        assertEquals(path, events.single().context())
        assertTrue(key.reset())
        assertNull(service.poll(1, TimeUnit.MILLISECONDS))
        assertSame(path, key.watchable())
    }

    @Test fun resetRequeuesWhenMoreEventsRemain() {
        val service = Service()
        val key = Key(service, JvmTestFileSystems.path("watched"))
        key.addEvent(StandardWatchEventKinds.ENTRY_CREATE, null)
        assertSame(key, service.poll())
        assertTrue(key.reset())
        assertSame(key, service.poll())
    }

    @Test fun tooManyEventsCollapseToOverflow() {
        val service = Service()
        val key = Key(service, JvmTestFileSystems.path("watched"))
        repeat(257) { key.addEvent(StandardWatchEventKinds.ENTRY_CREATE, JvmTestFileSystems.path("entry-$it")) }
        val event = key.pollEvents().single()
        assertSame(StandardWatchEventKinds.OVERFLOW, event.kind())
        assertNull(event.context())
    }

    @Test fun cancelInvalidatesAndCloseWakesService() {
        val service = Service()
        val key = Key(service, JvmTestFileSystems.path("watched"))
        key.cancel()
        assertFalse(key.isValid)
        assertFalse(key.reset())
        service.close()
        service.close()
        assertEquals(1, service.closeCount)
        assertThrows(ClosedWatchServiceException::class.java) { service.poll() }
        assertThrows(ClosedWatchServiceException::class.java) { service.take() }
    }
}
