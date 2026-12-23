/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.edit
import me.zhanghai.android.files.app.defaultSharedPreferences
import me.zhanghai.android.files.BuildConfig
import me.zhanghai.android.files.filejob.PendingDeletes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = HomeRepository(application)
    // The last reload's numbers right away; the reload below replaces them.
    private val _state = MutableLiveData(
        HomeNumbersCache.parse(defaultSharedPreferences.getString(NUMBERS_KEY, null)) ?: HomeState()
    )
    val state: LiveData<HomeState> = _state

    // Declared before init: its reload() uses it.
    private val auto = AutoReload(viewModelScope, QUIET_MS, MAX_WAIT_MS, MIN_PAUSE_MS, SystemClock::elapsedRealtime) { load() }

    // The folder list drops a confirmed delete at once (PendingDeletes). Recent files used to wait for MediaStore
    // and the quiet time below, about half a second. This is the same hand-off for the home row and the grid.
    private val recentDeletes = RecentDeleteFilter<RecentFile> { it.path }
    private val reloadGate = RecentReloadGate()

    private val pendingDeletesListener = PendingDeletes.Listener { finished ->
        val pending = PendingDeletes.paths
        val recent = if (finished) recentDeletes.onFinished(pending) else recentDeletes.onPending(pending)
        showRecent(recent)
    }

    // Restores and failed deletes may not produce a MediaStore notification.
    private val jobFinishedListener = PendingDeletes.FinishListener { mayChangeRecentFiles ->
        if (mayChangeRecentFiles) {
            recentDeletes.noteJobFinished()
            if (reloadGate.onJobFinished()) reload()
        }
    }

    init {
        _state.value?.let { state ->
            val recent = recentDeletes.onLoaded(state.recentFiles, PendingDeletes.paths)
            if (recent != null && recent !== state.recentFiles) _state.value = state.copy(recentFiles = recent)
        }
        PendingDeletes.addListener(pendingDeletesListener)
        PendingDeletes.addFinishListener(jobFinishedListener)
        reload()
    }

    /** Stopped since the last resume, not just rotated: coming back reloads (HomeFragment.onResume). */
    var hidden = false

    private val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = auto.signal()

        override fun onChange(selfChange: Boolean, uri: android.net.Uri?) {
            // Rows of missing files Ordo asked MediaStore to drop come back as a change: the numbers already left
            // them out, so a reload would only repeat itself.
            val own = StaleMedia.isForgotten(uri?.lastPathSegment?.toLongOrNull())
            if (BuildConfig.DEBUG) Log.d(TAG, "change $uri" + if (own) " (forgotten row, ignored)" else "")
            if (!own) auto.signal()
        }
    }
    /**
     * Follows MediaStore while the home screen is visible: new, changed or deleted files reload it on their own.
     * Off while hidden, so nothing runs in the background; coming back reloads anyway (HomeFragment.onResume).
     * A job that ended during a rotation is read here: hidden is still false, so the resume reload does not run.
     */
    fun watchChanges(watch: Boolean) {
        val (changed, readNow) = reloadGate.setWatching(watch, hidden)
        if (!changed) return
        val resolver = getApplication<Application>().contentResolver
        if (watch) {
            resolver.registerContentObserver(MediaStore.Files.getContentUri("external"), true, mediaObserver)
        } else {
            resolver.unregisterContentObserver(mediaObserver)
            auto.stop()
        }
        if (readNow) reload()
    }

    override fun onCleared() {
        PendingDeletes.removeListener(pendingDeletesListener)
        PendingDeletes.removeFinishListener(jobFinishedListener)
        watchChanges(false)
    }

    /** Puts [recent] on screen. A shorter list is the confirmed delete leaving; device tests time that log line. */
    private fun showRecent(recent: List<RecentFile>) {
        val state = _state.value ?: return
        if (recent == state.recentFiles) return
        val dropped = recent.size < state.recentFiles.size
        _state.value = state.copy(recentFiles = recent)
        if (BuildConfig.DEBUG && dropped) Log.d(TAG, "recent drop")
    }

    fun reload() = auto.reloadNow()

    /** Storage access was revoked: drop the numbers and recent files of the last load, also the cached ones. */
    fun clear() {
        defaultSharedPreferences.edit { remove(NUMBERS_KEY) }
        val empty = HomeState(isLoading = false)
        if (_state.value != empty) _state.value = empty
    }

    private suspend fun load() {
        val generation = recentDeletes.generation
        // Device tests count reloads in the log; release builds stay quiet.
        if (BuildConfig.DEBUG) Log.d(TAG, "reload")
        _state.value = _state.value?.copy(isLoading = true)
        val quickAccess = repository.loadQuickAccess()
        val visibleQuickAccess = withContext(Dispatchers.IO) {
            repository.filterQuickAccess(quickAccess)
        }
        // Show the folders as soon as their lightweight directory checks finish; do not make them wait for
        // the full MediaStore scan and its per-file existence checks.
        _state.value = _state.value?.copy(quickAccess = visibleQuickAccess)
        val storages = withContext(Dispatchers.IO) { repository.loadStorages() }
        // The storage card needs only statfs: on a cold start it shows at once, not after the media scan.
        // Later reloads keep the old card until the sections arrive, so held bars grow in together (HomeFragment.onResume).
        if (_state.value?.storages.isNullOrEmpty()) _state.value = _state.value?.copy(storages = storages)
        val partial = withContext(Dispatchers.IO) { repository.load(visibleQuickAccess, storages) }
        val sections = _state.value?.withSections(partial) ?: return
        val recent = recentDeletes.onLoaded(partial.recentFiles, PendingDeletes.paths, generation)
        if (recent == null) {
            // A stale read must leave the delete hold intact until the pending refresh finishes.
            val state = _state.value
            if (state != null && state.isLoading) _state.value = state.copy(isLoading = false)
            return
        }
        reloadGate.markReloaded()
        _state.value = if (recent === sections.recentFiles) sections else sections.copy(recentFiles = recent)
        if (BuildConfig.DEBUG) Log.d(TAG, "reload sections")
        val counts = withContext(Dispatchers.IO) { repository.loadCounts(partial) }
        if (generation != recentDeletes.generation) return
        _state.value = _state.value?.withCounts(counts)
        _state.value?.let { done -> defaultSharedPreferences.edit { putString(NUMBERS_KEY, HomeNumbersCache.format(done)) } }
        if (BuildConfig.DEBUG) Log.d(TAG, "reload done")
    }

    companion object {
        private const val TAG = "HomeViewModel"
        private const val NUMBERS_KEY = "home_numbers"
        private const val QUIET_MS = 800L
        private const val MAX_WAIT_MS = 3000L
        // The rhythm MAX_WAIT_MS already gives fast loads during a long copy; slow loads (large libraries) get it too.
        private const val MIN_PAUSE_MS = 3000L
    }
}
