/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.extract

import java.io.Closeable

internal class ExtractCancellation(
    private val cancelProvider: () -> Unit,
    private val execute: (() -> Unit) -> Unit = { Thread(it, "extract-cancel").start() }
) {
    private val resources = mutableSetOf<Closeable>()
    @Volatile var isCancelled = false
        private set

    fun register(resource: Closeable): Boolean {
        synchronized(resources) {
            if (!isCancelled) {
                resources.add(resource)
                return true
            }
        }
        runCatching { resource.close() }
        return false
    }

    fun unregister(resource: Closeable) {
        synchronized(resources) { resources.remove(resource) }
    }

    fun cancel() {
        val closing = synchronized(resources) {
            if (isCancelled) return
            isCancelled = true
            resources.toList().also { resources.clear() }
        }
        // A provider's cancellation handler may block independently of stream closure.
        execute { runCatching { cancelProvider() } }
        closing.forEach { resource -> execute { runCatching { resource.close() } } }
    }
}
