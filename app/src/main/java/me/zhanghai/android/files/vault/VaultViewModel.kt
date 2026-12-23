/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.vault

import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.viewer.video.vault.VaultVideos

class VaultViewModel : ViewModel() {
    private val _isUnlocked = MutableLiveData(false)
    val isUnlocked: LiveData<Boolean> = _isUnlocked

    private val _items = MutableLiveData<List<VaultEntry>>(emptyList())
    val items: LiveData<List<VaultEntry>> = _items

    private val _sections = MutableLiveData(listOf(VaultStore.DEFAULT_SECTION))
    val sections: LiveData<List<String>> = _sections

    fun createSection(name: String) = runStoreAction { Vault.store.createSection(name) }
    fun createFolder(parentPath: String, name: String) =
        runStoreAction { Vault.store.createFolder(parentPath, name) }
    fun renameSection(oldName: String, newName: String) =
        runStoreAction { Vault.store.renameSection(oldName, newName) }
    fun deleteSection(name: String) = runStoreAction { Vault.store.deleteSection(name) }
    fun moveSection(name: String, newParentPath: String) =
        runStoreAction { Vault.store.moveSection(name, newParentPath) }
    fun moveToSection(entries: List<VaultEntry>, section: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { Vault.store.moveToSection(entries, section) }
                reload()
                onSuccess()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun runStoreAction(action: () -> Unit) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
                reload()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    // Whether the vault itself could not be read, as opposed to being empty.
    private val _hasError = MutableLiveData(false)
    val hasError: LiveData<Boolean> = _hasError
    private val _isKeyLost = MutableLiveData(false)
    val isKeyLost: LiveData<Boolean> = _isKeyLost

    // One-shot result of open(); the fragment calls consumeOpenedFile().
    private val _openedFile = MutableLiveData<Pair<Uri, VaultEntry>?>()
    val openedFile: LiveData<Pair<Uri, VaultEntry>?> = _openedFile

    val selectedIds = mutableSetOf<String>()

    private var viewerStartedAt = 0L

    private var reloadJob: Job? = null

    fun unlock() {
        _isUnlocked.value = true
        reload()
    }

    fun lock() {
        if (_isUnlocked.value != true) {
            return
        }
        _isUnlocked.value = false
        _items.value = emptyList()
        selectedIds.clear()
        // A viewer or player still open loses its file too.
        VaultProvider.revokeAll()
        VaultVideos.revokeAll()
    }

    // A viewer on top of the vault must not lock it right away, or the file it shows would be
    // deleted under it. Coming back later than the timeout locks instead.
    fun onStop() {
        if (viewerStartedAt == 0L) {
            lock()
        }
    }

    fun onStart() {
        if (viewerStartedAt != 0L) {
            if (SystemClock.elapsedRealtime() - viewerStartedAt > VIEWER_TIMEOUT_MILLIS) {
                lock()
            }
            viewerStartedAt = 0
        }
    }

    fun reload() {
        if (_isUnlocked.value != true) {
            return
        }
        _isLoading.value = true
        // A slower earlier load must not put back entries that were restored or deleted since.
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch {
            var keyLost = false
            val items = withContext(Dispatchers.IO) {
                try {
                    val loaded = Vault.store.entries()
                    _sections.postValue(Vault.store.sections())
                    loaded
                } catch (e: IOException) {
                    e.printStackTrace()
                    keyLost = e is VaultKeyLostException
                    null
                }
            }
            _isLoading.value = false
            // Locked while loading.
            if (_isUnlocked.value != true) {
                return@launch
            }
            selectedIds.retainAll(items.orEmpty().map { it.id }.toSet())
            _hasError.value = items == null
            _isKeyLost.value = keyLost
            _items.value = items.orEmpty()
        }
    }

    /** Hands [entry] to a viewer: it decrypts while reading, nothing is written out. */
    fun open(entry: VaultEntry) {
        if (_isUnlocked.value == true) {
            _openedFile.value = VaultProvider.grant(entry) to entry
        }
    }

    fun consumeOpenedFile() {
        _openedFile.value = null
        onViewerStarted()
    }

    /** A viewer is on top: stopping now must not lock the vault under it. */
    fun onViewerStarted() {
        viewerStartedAt = SystemClock.elapsedRealtime()
    }

    fun delete(entries: List<VaultEntry>) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                try {
                    entries.forEach { Vault.store.delete(it) }
                } catch (e: IOException) {
                    e.printStackTrace()
                }
            }
            reload()
        }
    }

    override fun onCleared() {
        VaultProvider.revokeAll()
        VaultVideos.revokeAll()
    }

    companion object {
        private const val VIEWER_TIMEOUT_MILLIS = 2 * 60 * 1000L
    }
}
