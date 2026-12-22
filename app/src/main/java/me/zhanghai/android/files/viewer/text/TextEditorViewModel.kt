/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.viewer.text

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.Parcelable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java8.nio.file.Path
import java8.nio.file.attribute.FileTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.filejob.FileJobService
import me.zhanghai.android.files.filejob.writeStamp
import me.zhanghai.android.files.provider.common.readAllBytes
import me.zhanghai.android.files.provider.common.size
import me.zhanghai.android.files.trash.Trash
import me.zhanghai.android.files.util.ActionState
import me.zhanghai.android.files.util.DataState
import me.zhanghai.android.files.util.isFinished
import me.zhanghai.android.files.util.isReady
import me.zhanghai.android.files.util.toError
import me.zhanghai.android.files.util.toLoading
import java.io.IOException
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

class TextEditorViewModel(
    file: Path,
    private val externalFileStorageRoots: List<String>?
) : ViewModel() {
    private val _file = MutableStateFlow(file)
    val file = _file.asStateFlow()

    private val _bytesState = MutableStateFlow<DataState<ByteArray>>(DataState.Loading())

    private var loadJob: Job? = null
    private var reloadJob: Job? = null

    init {
        viewModelScope.launch {
            _file.collectLatest {
                loadJob?.cancel()?.also { loadJob = null }
                reloadJob?.cancel()?.also { reloadJob = null }
                loadJob = launch {
                    mapFileToBytesState(it)
                    if (isActive) {
                        loadJob = null
                    }
                }
            }
        }
    }

    fun reload() {
        viewModelScope.launch {
            loadJob?.cancel()?.also { loadJob = null }
            reloadJob?.cancel()?.also { reloadJob = null }
            reloadJob = launch {
                mapFileToBytesState(_file.value)
                if (isActive) {
                    reloadJob = null
                }
            }
        }
    }

    private suspend fun mapFileToBytesState(file: Path) {
        _bytesState.value = _bytesState.value.toLoading()
        try {
            var stamp: Pair<FileTime, Long>? = null
            val bytes = runInterruptible(Dispatchers.IO) {
                // Before reading: a change during the read then shows as a change, never as none.
                stamp = file.writeStamp()
                if (externalFileStorageRoots != null) {
                    readExternalFile(file, externalFileStorageRoots)
                } else {
                    val size = file.size()
                    if (size > MAX_FILE_SIZE) {
                        throw IOException("File size $size is too large")
                    }
                    file.readAllBytes()
                }
            }
            currentCoroutineContext().ensureActive()
            loadedStamp = stamp
            _bytesState.value = DataState.Success(bytes)
        } catch (e: CancellationException) {
            e.printStackTrace()
        } catch (e: Exception) {
            _bytesState.value = _bytesState.value.toError(e)
        }
    }

    private var loadedStamp: Pair<FileTime, Long>? = null

    val encoding = MutableStateFlow(StandardCharsets.UTF_8)

    private val _textState = MutableStateFlow<DataState<String>>(DataState.Loading())
    val textState = _textState.asStateFlow()

    init {
        viewModelScope.launch {
            _bytesState.combine(encoding) { bytesState, encoding -> bytesState to encoding }
                .collectLatest { (bytesState, encoding) ->
                    when (bytesState) {
                        is DataState.Loading -> _textState.value = _textState.value.toLoading()
                        is DataState.Success -> {
                            _textState.value = _textState.value.toLoading()
                            try {
                                val (text, lossy) = withContext(Dispatchers.Default) {
                                    decodeText(bytesState.data, encoding)
                                }
                                currentCoroutineContext().ensureActive()
                                isDecodedLossy = lossy
                                _textState.value = DataState.Success(text)
                            } catch (e: CancellationException) {
                                e.printStackTrace()
                            } catch (e: Exception) {
                                _textState.value = _textState.value.toError(e)
                            }
                        }
                        is DataState.Error ->
                            _textState.value = _textState.value.toError(bytesState.throwable)
                    }
                }
        }
    }

    private var isDecodedLossy = false

    /** True when saving [text] would not write back what was read or typed (see [decodeText]). */
    fun savingLosesText(text: String): Boolean =
        isDecodedLossy || !encodes(encoding.value, text)

    val isTextChanged = MutableStateFlow(false)

    private val _writeFileState =
        MutableStateFlow<ActionState<Pair<Path, String>, Unit>>(ActionState.Ready())
    val writeFileState = _writeFileState.asStateFlow()

    fun writeFile(path: Path, text: String, context: Context) {
        viewModelScope.launch {
            check(_writeFileState.value.isReady)
            val argument = path to text
            _writeFileState.value = ActionState.Running(argument)
            val bytes = withContext(Dispatchers.Default) {
                text.toByteArray(encoding.value)
            }
            val listener: (Boolean) -> Unit = { successful ->
                viewModelScope.launch {
                    if (successful) {
                        // Our own save is not a change by another app; Save stays off until this is read.
                        loadedStamp = withContext(Dispatchers.IO) { path.writeStamp() }
                        loadJob?.cancel()?.also { loadJob = null }
                        reloadJob?.cancel()?.also { reloadJob = null }
                        _bytesState.value = DataState.Success(bytes)
                    }
                    _writeFileState.value = if (successful) {
                        ActionState.Success(argument, Unit)
                    } else {
                        // The error will be toasted by service so we should never show it in UI, but we
                        // need a non-null value here.
                        ActionState.Error(argument, Throwable())
                    }
                }
            }
            if (externalFileStorageRoots != null) {
                FileJobService.writeExternalText(
                    path, bytes, externalFileStorageRoots, context, loadedStamp, listener
                )
            } else {
                FileJobService.write(path, bytes, context, loadedStamp, listener)
            }
        }
    }

    fun finishWritingFile() {
        viewModelScope.launch {
            check(_writeFileState.value.isFinished)
            _writeFileState.value = ActionState.Ready()
        }
    }

    private var editTextSavedState: Parcelable? = null

    fun setEditTextSavedState(editTextSavedState: Parcelable?) {
        this.editTextSavedState = editTextSavedState
    }

    fun removeEditTextSavedState(): Parcelable? {
        val savedState = editTextSavedState
        editTextSavedState = null
        return savedState
    }

    companion object {
        private const val MAX_FILE_SIZE = 1024 * 1024.toLong()
    }

    private fun readExternalFile(file: Path, storageRoots: List<String>): ByteArray {
        val descriptor = ParcelFileDescriptor.open(
            File(file.toString()), ParcelFileDescriptor.MODE_READ_ONLY
        )
        descriptor.use {
            val target = try {
                File("/proc/self/fd/${descriptor.fd}").canonicalPath
            } catch (e: IOException) {
                throw IOException("Cannot resolve opened text file", e)
            }
            if (allowExternalTextEditorTarget(
                    fileUri(target), storageRoots, emptySet(), isTrash = { Trash.rootOf(it) == null }
                ) { it } == null) {
                throw SecurityException("Opened text file left shared storage")
            }
            val size = descriptor.statSize
            if (size < 0 || size > MAX_FILE_SIZE) {
                throw IOException("File size $size is too large")
            }
            return ParcelFileDescriptor.AutoCloseInputStream(descriptor).use {
                val bytes = ByteArray((MAX_FILE_SIZE + 1).toInt())
                var sizeRead = 0
                while (sizeRead < bytes.size) {
                    val count = it.read(bytes, sizeRead, bytes.size - sizeRead)
                    if (count < 0) break
                    sizeRead += count
                }
                if (sizeRead > MAX_FILE_SIZE) {
                    throw IOException("File grew beyond $MAX_FILE_SIZE bytes while reading")
                }
                bytes.copyOf(sizeRead)
            }
        }
    }
}

/**
 * The text and whether it is lossy: bytes that are not valid in [charset] (a binary file, another
 * encoding) become U+FFFD, so saving would write something else than the file held.
 */
internal fun decodeText(bytes: ByteArray, charset: Charset): Pair<String, Boolean> =
    try {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString() to false
    } catch (e: CharacterCodingException) {
        String(bytes, charset) to true
    }

/** False when [charset] cannot store every character of [text]; saving would write "?" instead. */
internal fun encodes(charset: Charset, text: String): Boolean =
    charset.canEncode() && charset.newEncoder().canEncode(text)
