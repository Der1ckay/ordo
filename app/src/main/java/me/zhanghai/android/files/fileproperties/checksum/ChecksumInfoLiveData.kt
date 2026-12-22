/*
 * Copyright (c) 2024 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.fileproperties.checksum

import android.os.AsyncTask
import java8.nio.file.Path
import me.zhanghai.android.files.fileproperties.PathObserverLiveData
import me.zhanghai.android.files.provider.common.newInputStream
import me.zhanghai.android.files.util.Failure
import me.zhanghai.android.files.util.Loading
import me.zhanghai.android.files.util.Stateful
import me.zhanghai.android.files.util.Success
import me.zhanghai.android.files.util.toHexString
import me.zhanghai.android.files.util.valueCompat
import java.io.InputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicInteger

/** Reads [inputStream] to its end; returns null if [isCancelled] became true meanwhile. */
internal fun computeChecksumInfo(inputStream: InputStream, isCancelled: () -> Boolean): ChecksumInfo? {
    val messageDigests = ChecksumInfo.Algorithm.entries.associateWith { it.createMessageDigest() }
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        if (isCancelled()) {
            return null
        }
        val readSize = inputStream.read(buffer)
        if (readSize == -1) {
            break
        }
        messageDigests.values.forEach { it.update(buffer, 0, readSize) }
    }
    return ChecksumInfo(messageDigests.mapValues { it.value.digest().toHexString() })
}

class ChecksumInfoLiveData(path: Path) : PathObserverLiveData<Stateful<ChecksumInfo>>(path) {
    private var future: Future<Unit>? = null

    // Hashing a whole (possibly huge or remote) file is only started once the tab is shown.
    private var started = false

    private val generation = AtomicInteger()

    init {
        value = Loading(null)
        observe()
    }

    fun start() {
        if (!started) {
            started = true
            load()
        }
    }

    override fun loadValue() {
        if (started) {
            load()
        }
    }

    fun reload() {
        started = true
        load()
    }

    private fun load() {
        future?.cancel(true)
        val currentGeneration = generation.incrementAndGet()
        val isCancelled = { generation.get() != currentGeneration || Thread.interrupted() }
        value = Loading(value?.value)
        future = (AsyncTask.THREAD_POOL_EXECUTOR as ExecutorService).submit<Unit> {
            val value = try {
                val checksumInfo = path.newInputStream().use { computeChecksumInfo(it, isCancelled) }
                    ?: return@submit
                Success(checksumInfo)
            } catch (e: Exception) {
                Failure(valueCompat.value, e)
            }
            if (generation.get() == currentGeneration) {
                postValue(value)
            }
        }
    }

    override fun close() {
        super.close()

        generation.incrementAndGet()
        future?.cancel(true)
    }
}
