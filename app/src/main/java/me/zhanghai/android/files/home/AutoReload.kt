/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Repository reads cannot be cancelled reliably, so every reload shares one running load and one pending refresh.
class AutoReload(
    private val scope: CoroutineScope,
    quietMs: Long,
    maxWaitMs: Long,
    private val minPauseMs: Long,
    private val now: () -> Long,
    private val load: suspend () -> Unit
) {
    private val debounce = ReloadDebounce(quietMs, maxWaitMs)
    private var pending: Job? = null
    private var running: Job? = null
    private var dirty = false
    private var immediate = false
    private var nextAuto = 0L
    private var pausing: Job? = null

    fun reloadNow() {
        pending?.cancel()
        debounce.reset()
        if (running?.isActive == true) {
            dirty = true
            immediate = true
            return
        }
        dirty = false
        immediate = false
        start()
    }

    fun signal() {
        // A load already waiting out its pause will see this change too; restarting the quiet time would only delay it.
        if (pausing?.isActive == true) return
        pending?.cancel()
        val wait = debounce.delayFor(now())
        pending = scope.launch {
            delay(wait)
            debounce.reset()
            if (running?.isActive == true) dirty = true else startAfterPause()
        }
    }

    /** Signals stop counting (the screen is hidden); a load already running finishes. */
    fun stop() {
        pending?.cancel()
        debounce.reset()
        dirty = false
        immediate = false
    }

    private fun start() {
        running = scope.launch {
            load()
            nextAuto = now() + minPauseMs
            if (dirty) {
                dirty = false
                val readNow = immediate
                immediate = false
                // This refresh also covers changes still waiting for their quiet time.
                pending?.cancel()
                debounce.reset()
                pending = scope.launch { if (readNow) start() else startAfterPause() }
            }
        }
    }

    private suspend fun startAfterPause() {
        pausing = currentCoroutineContext()[Job]
        delay(nextAuto - now())
        start()
    }
}
