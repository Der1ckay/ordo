/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

import java8.nio.file.Path

/**
 * What the recent-files row shows across a delete. A confirmed delete leaves at once. Those paths stay out when the
 * job ends, so the row does not flash them back before the next read. The next [onLoaded] from a read that started
 * after [noteJobFinished] is that read: a file that is still there (the delete failed or was cancelled, or a later
 * job put it back) is in the list and shows again. A read that started earlier is ignored, so it cannot clear [held].
 */
internal class RecentDeleteFilter<T>(private val pathOf: (T) -> Path) {
    private var loaded: List<T> = emptyList()
    private var pendingSeen: Set<Path> = emptySet()
    private var held: Set<Path> = emptySet()

    /** Bumped in [noteJobFinished]. A read captures it when it starts and passes it back to [onLoaded]. */
    var generation: Int = 0
        private set

    /** A file job ended. The read that was already running started against the previous generation. */
    fun noteJobFinished() {
        generation++
    }

    /**
     * [startedGeneration] is [generation] from when the read started. Null: that read is older than a job that has
     * ended since, and the list already on screen stays.
     */
    fun onLoaded(files: List<T>, pending: Set<Path>, startedGeneration: Int = generation): List<T>? {
        if (startedGeneration != generation) return null
        loaded = files
        pendingSeen = pending
        held = emptySet()
        return showing()
    }

    /** [pending] is every path a delete job is still removing. */
    fun onPending(pending: Set<Path>): List<T> {
        pendingSeen = pending
        return showing()
    }

    /** A job ended. [pending] is what other jobs still hold; the paths just released stay hidden until [onLoaded]. */
    fun onFinished(pending: Set<Path>): List<T> {
        held = held + (pendingSeen - pending)
        pendingSeen = pending
        return showing()
    }

    private fun showing(): List<T> {
        if (pendingSeen.isEmpty() && held.isEmpty()) return loaded
        val kept = loaded.filter { pathOf(it) !in pendingSeen && pathOf(it) !in held }
        return if (kept.size == loaded.size) loaded else kept
    }
}
