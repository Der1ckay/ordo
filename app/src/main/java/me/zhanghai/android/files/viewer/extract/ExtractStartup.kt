/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.extract

import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import me.zhanghai.android.files.app.application

private val cleanupStarted = AtomicBoolean()

internal fun cleanUpExtractCopies() {
    if (!cleanupStarted.compareAndSet(false, true)) return
    Thread({
        runCatching {
            val cache = application.cacheDir
            ExtractCopies.deleteStale(File(cache, ExtractCache.DIRECTORY))
            // Old releases left flat cache files which must also expire after process death.
            ExtractCopies.deleteStale(File(cache, "extract_open"))
        }.onFailure { it.printStackTrace() }
    }, "extract-startup").start()
}
