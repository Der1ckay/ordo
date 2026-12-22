/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.util.concurrent.TimeUnit
import java8.nio.file.StandardWatchEventKinds
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PollingWatchServiceCoverageTest {
    @get:Rule val folder = TemporaryFolder()

    @Test(timeout = 10_000) fun pollerInvalidatesAndSignalsWhenWatchedDirectoryDisappears() {
        val directoryFile = folder.newFolder("disappearing")
        val directory = JvmTestFileSystems.path(directoryFile)
        val service = PollingWatchService()
        try {
            val key = service.register(
                directory,
                arrayOf(StandardWatchEventKinds.ENTRY_CREATE)
            )
            assertTrue(directoryFile.delete())

            var signalled = service.poll(5, TimeUnit.SECONDS)
            while (signalled == null && key.isValid) {
                signalled = service.poll(100, TimeUnit.MILLISECONDS)
            }

            assertSame(key, signalled)
            assertFalse(key.isValid)
        } finally {
            service.close()
        }
    }
}
