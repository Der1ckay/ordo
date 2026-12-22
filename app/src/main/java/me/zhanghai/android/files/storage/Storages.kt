/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.storage

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import me.zhanghai.android.files.provider.ftp.client.Client as FtpClient
import me.zhanghai.android.files.provider.sftp.client.Client as SftpClient
import me.zhanghai.android.files.provider.smb.client.Client as SmbClient
import me.zhanghai.android.files.provider.webdav.client.Client as WebDavClient
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.removeFirst
import me.zhanghai.android.files.util.valueCompat

object Storages {
    fun addOrReplace(storage: Storage) {
        var old: Storage? = null
        val storages = Settings.STORAGES.valueCompat.toMutableList().apply {
            val index = indexOfFirst { it.id == storage.id }
            if (index != -1) {
                old = this[index]
                this[index] = storage
            } else {
                this += storage
            }
        }
        Settings.STORAGES.putValue(storages)
        old?.let { disconnectLater(it) }
    }

    fun replace(storage: Storage) {
        val storages = Settings.STORAGES.valueCompat.toMutableList()
        val index = storages.indexOfFirst { it.id == storage.id }
        // Removed meanwhile (an edit screen opened twice): nothing to replace.
        if (index == -1) return
        val old = storages[index]
        storages[index] = storage
        Settings.STORAGES.putValue(storages)
        disconnectLater(old)
    }

    fun move(fromPosition: Int, toPosition: Int) {
        val bookmarkDirectories = Settings.STORAGES.valueCompat.toMutableList()
            .apply { add(toPosition, removeAt(fromPosition)) }
        Settings.STORAGES.putValue(bookmarkDirectories)
    }

    fun remove(storage: Storage) {
        val bookmarkDirectories = Settings.STORAGES.valueCompat.toMutableList()
            .apply { removeFirst { it.id == storage.id } }
        Settings.STORAGES.putValue(bookmarkDirectories)
        disconnectLater(storage)
    }

    // Callers are on the main thread, and closing a connection talks to the server.
    @OptIn(DelicateCoroutinesApi::class)
    private fun disconnectLater(storage: Storage) {
        GlobalScope.launch(Dispatchers.IO) { disconnect(storage) }
    }

    /**
     * Closes cached connections to a network server, so that edited or removed credentials stop
     * working (they are cached per server, not per storage).
     */
    fun disconnect(storage: Storage) {
        when (storage) {
            is FtpServer -> FtpClient.disconnect(storage.authority)
            is SftpServer -> SftpClient.disconnect(storage.authority)
            is SmbServer -> SmbClient.disconnect(storage.authority)
            is WebDavServer -> WebDavClient.disconnect(storage.authority)
            else -> {}
        }
    }
}
