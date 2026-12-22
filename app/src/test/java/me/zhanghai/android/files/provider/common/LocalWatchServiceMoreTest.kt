/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import java8.nio.channels.SeekableByteChannel
import java8.nio.file.ClosedWatchServiceException
import java8.nio.file.StandardOpenOption
import java8.nio.file.StandardWatchEventKinds
import java8.nio.file.WatchEvent
import me.zhanghai.android.files.provider.FileSystemProviders
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalWatchServiceMoreTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun eventIsDeliveredToExactPathAndParentButNotAnUnrelatedPath() {
        val service = LocalWatchService()
        try {
            val directory = JvmTestFileSystems.path("/watch/directory")
            val child = directory.resolve("child")
            val parentKey = service.register(
                directory, arrayOf(StandardWatchEventKinds.ENTRY_DELETE)
            )
            val childKey = service.register(
                child, arrayOf(StandardWatchEventKinds.ENTRY_DELETE)
            )
            val unrelatedKey = service.register(
                JvmTestFileSystems.path("/watch/other"),
                arrayOf(StandardWatchEventKinds.ENTRY_DELETE)
            )

            LocalWatchService.onEntryDeleted(child)

            assertEquals(setOf(parentKey, childKey), setOf(service.poll(), service.poll()))
            assertNull(service.poll())
            assertEquals(child, parentKey.pollEvents().single().context())
            assertEquals(child, childKey.pollEvents().single().context())
            assertTrue(unrelatedKey.pollEvents().isEmpty())
        } finally {
            service.close()
        }
    }

    @Test fun registeringAgainUpdatesKindsAndOverflowModeReplacesTheContext() {
        val service = LocalWatchService()
        val oldOverflow = FileSystemProviders.overflowWatchEvents
        try {
            val directory = JvmTestFileSystems.path("/watch/directory")
            val child = directory.resolve("child")
            val key = service.register(directory, arrayOf(StandardWatchEventKinds.ENTRY_CREATE))
            assertSame(
                key,
                service.register(directory, arrayOf(StandardWatchEventKinds.ENTRY_MODIFY))
            )
            LocalWatchService.onEntryCreated(child)
            assertNull(service.poll())

            FileSystemProviders.overflowWatchEvents = true
            LocalWatchService.onEntryModified(child)
            assertSame(key, service.poll())
            val event = key.pollEvents().single()
            assertSame(StandardWatchEventKinds.OVERFLOW, event.kind())
            assertNull(event.context())
        } finally {
            FileSystemProviders.overflowWatchEvents = oldOverflow
            service.close()
        }
    }

    @Test fun unsupportedKindsAndModifiersAreRejectedAndOverflowRegistrationIsIgnored() {
        val service = LocalWatchService()
        try {
            val path = JvmTestFileSystems.path("/watch/directory")
            val unknownKind = object : WatchEvent.Kind<Any> {
                override fun name(): String = "UNKNOWN"
                override fun type(): Class<Any> = Any::class.java
            }
            val modifier = object : WatchEvent.Modifier {
                override fun name(): String = "CUSTOM"
            }
            assertThrows(UnsupportedOperationException::class.java) {
                service.register(path, arrayOf(unknownKind))
            }
            assertThrows(UnsupportedOperationException::class.java) {
                service.register(
                    path, arrayOf(StandardWatchEventKinds.ENTRY_CREATE), modifier
                )
            }
            val key = service.register(path, arrayOf(StandardWatchEventKinds.OVERFLOW))
            LocalWatchService.onEntryCreated(path.resolve("child"))
            assertNull(service.poll())
            assertTrue(key.pollEvents().isEmpty())
        } finally {
            service.close()
        }
    }

    @Test fun forceableAndNonForceableChannelWrappersNotifyForMutatingOperations() {
        val service = LocalWatchService()
        try {
            val nonForceablePath = JvmTestFileSystems.path("/watch/non-forceable")
            val nonForceableKey = service.register(
                nonForceablePath, arrayOf(StandardWatchEventKinds.ENTRY_MODIFY)
            )
            val nonForceable = NotifyEntryModifiedSeekableByteChannel(
                MemoryChannel(), nonForceablePath
            )
            assertFalse(nonForceable is ForceableChannel)
            nonForceable.write(ByteBuffer.wrap(byteArrayOf(1, 2)))
            nonForceable.truncate(1)
            nonForceable.close()
            assertEquals(3, nonForceableKey.pollEvents().single().count())

            val file = folder.newFile("forceable.bin")
            val forceablePath = JvmTestFileSystems.path(file)
            val forceableKey = service.register(
                forceablePath, arrayOf(StandardWatchEventKinds.ENTRY_MODIFY)
            )
            val forceable = NotifyEntryModifiedSeekableByteChannel(
                forceablePath.newByteChannel(
                    StandardOpenOption.READ, StandardOpenOption.WRITE
                ),
                forceablePath
            )
            assertTrue(forceable is ForceableChannel)
            forceable.write(ByteBuffer.wrap(byteArrayOf(3, 4)))
            (forceable as ForceableChannel).force(true)
            forceable.truncate(1)
            forceable.close()
            assertEquals(3, forceableKey.pollEvents().single().count())
        } finally {
            service.close()
        }
    }

    @Test fun closeMakesEveryQueueOperationFail() {
        val service = LocalWatchService()
        service.close()
        assertThrows(ClosedWatchServiceException::class.java) { service.poll() }
        assertThrows(ClosedWatchServiceException::class.java) {
            service.poll(1, TimeUnit.MILLISECONDS)
        }
        assertThrows(ClosedWatchServiceException::class.java) { service.take() }
    }

    private class MemoryChannel : SeekableByteChannel {
        private var position = 0
        private var size = 0
        private var open = true

        override fun read(dst: ByteBuffer): Int = -1
        override fun write(src: ByteBuffer): Int {
            val count = src.remaining()
            src.position(src.limit())
            position += count
            size = maxOf(size, position)
            return count
        }
        override fun position(): Long = position.toLong()
        override fun position(newPosition: Long): SeekableByteChannel = apply {
            position = newPosition.toInt()
        }
        override fun size(): Long = size.toLong()
        override fun truncate(size: Long): SeekableByteChannel = apply {
            this.size = minOf(this.size, size.toInt())
            position = minOf(position, this.size)
        }
        override fun isOpen(): Boolean = open
        override fun close() { open = false }
    }
}
