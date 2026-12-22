/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

// Keep invalidation until a fresh read succeeds, because stopping can drop a queued refresh.
internal class RecentReloadGate {
    private var watching = false
    private var needsReload = false

    fun onJobFinished(): Boolean {
        needsReload = true
        return watching
    }

    /**
     * First value: watching changed. Second: a job ended while the screen was not [hidden], so read now.
     * [hidden] is the screen that left for real (HomeFragment sets it only when this is not a rotation).
     */
    fun setWatching(watch: Boolean, hidden: Boolean): Pair<Boolean, Boolean> {
        if (watch == watching) return false to false
        watching = watch
        val read = watch && needsReload && !hidden
        return true to read
    }

    fun markReloaded() {
        needsReload = false
    }
}
