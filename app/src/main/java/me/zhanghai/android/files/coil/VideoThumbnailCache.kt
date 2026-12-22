/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.coil

import coil.disk.DiskCache
import java8.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException

/** Includes both the file revision and the requested rendering; no disk access on the UI thread. */
internal fun thumbnailKey(uri: String, size: Long, modifiedMs: Long, rendering: String): String =
    "thumbnail-v2:${uri.length}:$uri:$size:$modifiedMs:$rendering"

/** Context.getExternalFilesDirs returns <current user's volume>/Android/data/<package>/files. */
internal fun videoThumbnailRoots(externalFilesDirs: List<File?>): List<File> = externalFilesDirs.mapNotNull {
    val data = it?.parentFile?.parentFile
    val android = data?.parentFile
    if (it?.name == "files" && data?.name == "data" && android?.name == "Android") android.parentFile else null
}

/**
 * Only ordinary public files may leave a thumbnail on disk. Resolve symlinks before checking: an external alias
 * of vault-open is still private. Provider/remote/archive paths never become a File at the call site.
 */
internal fun canPersistVideoThumbnail(file: File?, publicRoots: List<File>): Boolean = try {
    val path = file?.canonicalFile
    val segments = path?.path?.split('/').orEmpty()
    path != null && publicRoots.any { path.path.startsWith(it.canonicalPath.trimEnd('/') + "/") } &&
        segments.none { it.equals("vault", true) || it.equals("vault-open", true) } &&
        segments.zipWithNext().none { (parent, child) ->
            parent.equals("Android", true) && (child.equals("data", true) || child.equals("obb", true))
        }
} catch (e: IOException) {
    false
} catch (e: SecurityException) {
    false
}

/** Re-read through the key's attribute provider, preserving its timestamp precision on every Android version. */
internal fun isVideoThumbnailSourceCurrent(
    attributes: BasicFileAttributes, readAttributes: () -> BasicFileAttributes
): Boolean = try {
    val current = readAttributes()
    current.size() == attributes.size() && current.lastModifiedTime() == attributes.lastModifiedTime()
} catch (e: IOException) {
    false
} catch (e: SecurityException) {
    false
}

/** MediaStore records only whole seconds; compare the file timestamp at the same granularity. */
internal fun isCurrentVideoThumbnail(indexSize: Long, indexSeconds: Long, size: Long, modifiedMs: Long): Boolean =
    indexSize == size && indexSeconds >= 0 && modifiedMs >= 0 &&
        indexSeconds == modifiedMs / 1000

/** Separate from Coil's source cache: custom DrawableResult fetchers are not saved there automatically. */
@OptIn(coil.annotation.ExperimentalCoilApi::class)
internal class VideoThumbnailCache(
    directory: File, maxBytes: Long = MAX_BYTES, cleanupDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val cache = DiskCache.Builder().directory(directory).maxSizeBytes(maxBytes)
        .cleanupDispatcher(cleanupDispatcher).build()

    fun read(key: String, allowed: Boolean): ByteArray? {
        if (!allowed) return null
        return try {
            cache.openSnapshot(key)?.use { it.data.toFile().readBytes() }
        } catch (e: IOException) {
            null
        }
    }

    fun write(key: String, allowed: Boolean, bytes: ByteArray) {
        if (!allowed) return
        try {
            val editor = cache.openEditor(key) ?: return
            try {
                editor.metadata.toFile().writeBytes(byteArrayOf())
                editor.data.toFile().writeBytes(bytes)
                editor.commit()
            } catch (e: Exception) {
                editor.abort()
                throw e
            }
        } catch (e: IOException) {
            // A full or cleared cache must never prevent displaying a thumbnail.
        }
    }

    companion object {
        const val MAX_BYTES = 64L * 1024 * 1024
    }
}

/** A cancelled native decode keeps its permit until it actually returns; queued rows do no work. */
internal class VideoThumbnailWork(parallelism: Int = 2) {
    private val localPermits = Semaphore(parallelism)
    private val providerPermits = Semaphore(1)

    suspend fun <T : Any> run(local: Boolean = true, block: suspend () -> T): T? = withTimeoutOrNull(10_000) {
        // Await cancellation must not join an uninterruptible native call. The worker owns the permit.
        val worker = CoroutineScope(currentCoroutineContext().minusKey(Job)).async {
            (if (local) localPermits else providerPermits).withPermit {
                currentCoroutineContext().ensureActive()
                block().also { currentCoroutineContext().ensureActive() }
            }
        }
        try {
            worker.await()
        } finally {
            // Cancel queued work immediately; running native work releases its permit only on return.
            worker.cancel()
        }
    }
}
