/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.ClosedWatchServiceException
import java8.nio.file.Path
import org.junit.Assert.assertThrows
import org.junit.Test

class AbstractWatchServiceCoverageTest {
    private class Service : AbstractWatchService<Key>() {
        override fun cancel(key: Key) = key.setInvalid()
        override fun onClose() = Unit
    }

    private class Key(service: Service, path: Path) : AbstractWatchKey<Key, Path>(service, path)

    @Test fun closedSentinelIsRequeuedForSubsequentWaiters() {
        val service = Service()
        service.close()

        assertThrows(ClosedWatchServiceException::class.java) { service.take() }
        assertThrows(ClosedWatchServiceException::class.java) { service.take() }
    }
}
