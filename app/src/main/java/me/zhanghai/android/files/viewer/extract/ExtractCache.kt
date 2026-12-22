/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.extract

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID

internal sealed class CopyResult {
    class Done(val bytes: Long) : CopyResult()
    object Cancelled : CopyResult()
    object NoSpace : CopyResult()
    object Incomplete : CopyResult()
}

internal object ExtractCache {
    const val DIRECTORY = "extract"
    private const val BUFFER = 64 * 1024
    private const val UNKNOWN_MARGIN = 1024 * 1024

    fun hasRoom(usableSpace: Long, bytes: Long?): Boolean = when {
        usableSpace <= 0L -> false
        bytes == null || bytes <= 0L -> true
        else -> usableSpace >= bytes
    }

    /**
     * Copies [input] into [target]. [bytes] is the source size when the provider knows it.
     * [spaceLeft] is read before the copy and, when the size is unknown, after each megabyte.
     */
    fun copy(
        input: InputStream,
        target: File,
        bytes: Long?,
        spaceLeft: () -> Long,
        onProgress: (copied: Long, total: Long?) -> Unit,
        isCancelled: () -> Boolean
    ): CopyResult {
        if (!hasRoom(spaceLeft(), bytes)) return CopyResult.NoSpace
        val total = bytes?.takeIf { it > 0L }
        try {
            target.outputStream().use { out ->
                val buffer = ByteArray(BUFFER)
                var copied = 0L
                var nextCheck = UNKNOWN_MARGIN.toLong()
                while (true) {
                    if (isCancelled()) return CopyResult.Cancelled
                    val n = try {
                        input.read(buffer)
                    } catch (e: IOException) {
                        if (isCancelled()) return CopyResult.Cancelled
                        throw e
                    }
                    if (n < 0) break
                    if (total == null && copied >= nextCheck) {
                        if (spaceLeft() < UNKNOWN_MARGIN) return CopyResult.NoSpace
                        nextCheck = copied + UNKNOWN_MARGIN
                    }
                    try {
                        out.write(buffer, 0, n)
                    } catch (e: IOException) {
                        if (isCancelled()) return CopyResult.Cancelled
                        if (spaceLeft() < n) return CopyResult.NoSpace
                        throw e
                    }
                    copied += n
                    onProgress(copied, total)
                }
                if (isCancelled()) return CopyResult.Cancelled
                // Providers report 0 or a wrong size for real data: only a stream that ended early counts.
                if (total != null && copied < total) return CopyResult.Incomplete
                return CopyResult.Done(copied)
            }
        } catch (e: IOException) {
            if (isCancelled()) return CopyResult.Cancelled
            if (spaceLeft() < BUFFER) return CopyResult.NoSpace
            throw e
        }
    }

    /** Keeps [file] only when the copy wrote bytes. Otherwise deletes it and drops the hold. */
    fun retain(result: CopyResult, file: File): Boolean {
        val keep = result is CopyResult.Done && result.bytes > 0L
        if (!keep) ExtractCopies.drop(file)
        return keep
    }

    fun isComplete(file: File, bytes: Long): Boolean =
        bytes > 0L && file.isFile && file.canRead() && file.length() == bytes
}

internal object ExtractCopies {
    const val MAX_AGE_MILLIS = 24 * 60 * 60 * 1000L
    private val inUse = mutableSetOf<String>()

    fun create(directory: File, name: String): File {
        val session = File(directory, UUID.randomUUID().toString())
        val file = File(session, ExtractOpen.cacheFileName(name))
        hold(file)
        try {
            if (!session.mkdirs()) throw IOException("Cannot create extraction session")
            return file
        } catch (e: Exception) {
            drop(file)
            throw e
        }
    }

    fun hold(file: File) = synchronized(inUse) {
        inUse.add(file.parentFile!!.absolutePath)
    }

    fun drop(file: File) = synchronized(inUse) {
        file.delete()
        file.parentFile!!.delete()
        inUse.remove(file.parentFile!!.absolutePath)
    }

    fun dropAsync(file: File) {
        Thread({ drop(file) }, "extract-cache").start()
    }

    fun deleteStale(directory: File, now: Long = System.currentTimeMillis()) {
        directory.listFiles()?.forEach { child ->
            synchronized(inUse) {
                // Registration and deletion share a lock so a live session cannot lose its copy.
                if (child.absolutePath !in inUse && child.lastModified() < now - MAX_AGE_MILLIS) {
                    child.deleteRecursively()
                }
            }
        }
    }
}
