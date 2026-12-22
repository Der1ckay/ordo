/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.extract

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.CancellationSignal
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java8.nio.file.Path
import java8.nio.file.Paths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.file.appPrivateUriRejected
import me.zhanghai.android.files.file.asMimeTypeOrNull
import me.zhanghai.android.files.file.isSupportedArchive

class ExtractViewModel : ViewModel() {
    sealed class Phase {
        data object Idle : Phase()
        data object Checking : Phase()
        class Copying(val name: String, val copied: Long, val total: Long?) : Phase()
        class Pick(val name: String) : Phase()
        class Ready(val directory: Path) : Phase()
        class Failed(val noSpace: Boolean) : Phase()
        data object Cancelled : Phase()
    }

    private val _phase = MutableLiveData<Phase>(Phase.Idle)
    val phase: LiveData<Phase> = _phase
    private val signal = CancellationSignal()
    private val cancellation = ExtractCancellation(signal::cancel)
    private var work: Job? = null
    private var started = false
    private var resultReceived = false
    var pickerLaunched = false
        private set

    @Volatile private var archive: Path? = null
    @Volatile private var cacheFile: File? = null
    @Volatile var completedBytes = -1L
        private set
    @Volatile var displayName: String = "archive"
        private set
    private var lastProgress = 0L

    val archivePath: Path?
        get() = archive

    fun cachePath(): String? = cacheFile?.absolutePath

    fun start(context: Context, intent: Intent) {
        if (started) return
        started = true
        val app = context.applicationContext
        val uri = intent.data
        val mime = intent.type
        displayName = ExtractOpen.displayName(uri?.lastPathSegment)
        _phase.value = Phase.Copying(displayName, 0, null)
        val granted = ExtractOpen.contentGranted(intent.flags)
        launchWork { prepare(app, uri, mime, granted) }
    }

    fun restore(archivePath: String, cachePath: String?, name: String?, picker: Boolean, bytes: Long) {
        if (started) return
        started = true
        displayName = ExtractOpen.displayName(name)
        pickerLaunched = picker
        completedBytes = bytes
        _phase.value = Phase.Checking
        launchWork {
            withContext(Dispatchers.IO) {
                archive = Paths.get(archivePath)
                cachePath?.let {
                    cacheFile = File(it).also { file -> ExtractCopies.hold(file) }
                }
                if (isReadable()) Phase.Pick(displayName) else Phase.Failed(false)
            }
        }
    }

    fun markPickerLaunched() {
        pickerLaunched = true
    }

    fun cancel() {
        _phase.value = Phase.Cancelled
        cancellation.cancel()
        work?.cancel()
    }

    fun selectDirectory(directory: Path?) {
        if (directory == null) {
            cancel()
            return
        }
        if (resultReceived || cancellation.isCancelled) return
        resultReceived = true
        val preparation = work
        launchWork {
            // Restored results can arrive before the background validation finishes.
            preparation?.join()
            if (_phase.value !is Phase.Pick) return@launchWork Phase.Failed(false)
            val readable = withContext(Dispatchers.IO) { isReadable() }
            if (readable) Phase.Ready(directory) else Phase.Failed(false)
        }
    }

    fun handOff(): File? {
        _phase.value = Phase.Idle
        return cacheFile.also { cacheFile = null }
    }

    override fun onCleared() {
        cancellation.cancel()
        work?.cancel()
        val job = work
        Thread({
            runBlocking { job?.join() }
            cacheFile?.let { ExtractCopies.drop(it) }
            cacheFile = null
        }, "extract-cache").start()
        super.onCleared()
    }

    private fun launchWork(block: suspend () -> Phase) {
        work = viewModelScope.launch {
            try {
                val outcome = block()
                if (cancellation.isCancelled) throw CancellationException()
                if (outcome !is Phase.Pick && outcome !is Phase.Ready) dropCache()
                _phase.value = outcome
            } catch (e: CancellationException) {
                dropCache()
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                dropCache()
                if (!cancellation.isCancelled) _phase.value = Phase.Failed(false)
            }
        }
    }

    private fun isReadable(): Boolean {
        val path = archive?.toString() ?: return false
        val file = cacheFile
        return if (file != null) {
            path == file.absolutePath && ExtractCache.isComplete(file, completedBytes)
        } else {
            ExtractOpen.acceptedFile(path) == path
        }
    }

    private suspend fun prepare(app: Context, uri: Uri?, mime: String?, granted: Boolean): Phase {
        if (uri == null || mime?.asMimeTypeOrNull()?.isSupportedArchive != true) {
            return Phase.Failed(false)
        }
        return withContext(Dispatchers.IO) {
            when (ExtractOpen.kind(uri.scheme)) {
                ExtractKind.FILE -> {
                    val canonical = ExtractOpen.acceptedFile(uri.path)
                        ?: return@withContext Phase.Failed(false)
                    displayName = ExtractOpen.displayName(File(canonical).name)
                    archive = Paths.get(canonical)
                    Phase.Pick(displayName)
                }
                ExtractKind.CONTENT ->
                    if (granted) prepareContent(app, uri) else Phase.Failed(false)
                ExtractKind.REJECT -> Phase.Failed(false)
            }
        }
    }

    private fun prepareContent(app: Context, uri: Uri): Phase {
        if (app.appPrivateUriRejected(uri.toString(), allowOpenCache = true)) return Phase.Failed(false)
        val resolver = app.contentResolver
        var size: Long? = null
        runCatching {
            resolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null, null, null, signal
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                        displayName = ExtractOpen.displayName(cursor.getString(nameIndex))
                    }
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        size = cursor.getLong(sizeIndex).takeIf { it >= 0L }
                    }
                }
            }
        }
        if (cancellation.isCancelled) throw CancellationException()
        report(0, size)
        val descriptor = resolver.openAssetFileDescriptor(uri, "r", signal)
            ?: return Phase.Failed(false)
        if (!cancellation.register(descriptor)) throw CancellationException()
        try {
            descriptor.use {
                val input = descriptor.createInputStream()
                if (!cancellation.register(input)) throw CancellationException()
                try {
                    input.use {
                        if (cancellation.isCancelled) throw CancellationException()
                        val file = ExtractCopies.create(
                            File(app.cacheDir, ExtractCache.DIRECTORY), displayName
                        )
                        cacheFile = file
                        val result = ExtractCache.copy(
                            input, file, size,
                            spaceLeft = { file.parentFile?.usableSpace ?: 0L },
                            onProgress = { copied, total -> report(copied, total) },
                            isCancelled = { cancellation.isCancelled }
                        )
                        if (!ExtractCache.retain(result, file)) {
                            cacheFile = null
                            return when (result) {
                                is CopyResult.NoSpace -> Phase.Failed(true)
                                is CopyResult.Cancelled -> throw CancellationException()
                                else -> Phase.Failed(false)
                            }
                        }
                        completedBytes = (result as CopyResult.Done).bytes
                        archive = Paths.get(file.absolutePath)
                        return Phase.Pick(displayName)
                    }
                } finally {
                    cancellation.unregister(input)
                }
            }
        } finally {
            cancellation.unregister(descriptor)
        }
    }

    private fun report(copied: Long, total: Long?) {
        val now = SystemClock.elapsedRealtime()
        if (copied != 0L && copied != total && now - lastProgress < 100L) return
        lastProgress = now
        val name = displayName
        viewModelScope.launch(Dispatchers.Main.immediate) {
            if (_phase.value is Phase.Copying && !cancellation.isCancelled) {
                _phase.value = Phase.Copying(name, copied, total)
            }
        }
    }

    private suspend fun dropCache() {
        val file = cacheFile ?: return
        cacheFile = null
        withContext(NonCancellable + Dispatchers.IO) { ExtractCopies.drop(file) }
    }
}
