/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.coil

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.CancellationSignal
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.drawable.toDrawable
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options
import coil.size.Dimension
import coil.size.Scale
import java8.nio.file.Path
import java8.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.filelist.isRemotePath
import me.zhanghai.android.files.provider.common.readAttributes
import me.zhanghai.android.files.provider.document.documentSupportsThumbnail
import me.zhanghai.android.files.provider.document.isDocumentPath
import me.zhanghai.android.files.provider.document.resolver.DocumentResolver
import me.zhanghai.android.files.provider.ftp.isFtpPath
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.setDataSource
import me.zhanghai.android.files.util.valueCompat
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Shared by the file/category grid, recents, analysis and the video library. */
internal class VideoThumbnailFetcher(
    private val data: Pair<Path, BasicFileAttributes>,
    private val options: Options
) : Fetcher {
    override suspend fun fetch(): FetchResult = work.run(local = data.first.isLinuxPath) {
        val (path, attributes) = data
        check(!path.isFtpPath && (!path.isRemotePath || Settings.READ_REMOTE_FILES_FOR_THUMBNAIL.valueCompat))
        val key = PathAttributesKeyer().key(data, options)
        // Fail closed: no content URI (including VaultProvider), archive, network or app-private file is persisted.
        val allowed = canPersistVideoThumbnail(
            if (path.isLinuxPath) path.toFile() else null,
            videoThumbnailRoots(options.context.getExternalFilesDirs(null).toList())
        )
        if (allowed && options.diskCachePolicy.readEnabled) {
            cache.read(key, true)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.let {
                return@run result(it)
            }
        }
        val width = (options.size.width as? Dimension.Pixels)?.px ?: 512
        val height = (options.size.height as? Dimension.Pixels)?.px ?: 384
        val platform = withSignal { signal ->
            when {
                path.isDocumentPath && attributes.documentSupportsThumbnail -> try {
                    DocumentResolver.getThumbnail(path as DocumentResolver.Path, width, height, signal)
                } catch (e: Exception) {
                    signal.throwIfCanceled()
                    null
                }
                // Do not ask MediaStore to persist a picture of private/decrypted input either.
                allowed -> MediaStoreThumbnail.loadVideo(options.context, path, attributes, width, height, signal)
                else -> null
            }
        }
        currentCoroutineContext().ensureActive()
        // These are fresh provider/retriever results, never bitmaps borrowed from Coil's memory cache.
        val decoded = platform ?: (VideoFrameFetcher(options.copy(
            config = options.config.toSoftware(), allowInexactSize = true
        )) {
            setDataSource(path)
        }.fetch() as DrawableResult).drawable.toBitmap()
        currentCoroutineContext().ensureActive()
        val frame = if (decoded.config?.isHardware == true) {
            checkNotNull(decoded.copy(Bitmap.Config.ARGB_8888, false)).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }
        val (scaledWidth, scaledHeight) = videoThumbnailSize(frame.width, frame.height, width, height, options.scale)
        val scaled = Bitmap.createScaledBitmap(frame, scaledWidth, scaledHeight, true)
        if (scaled !== frame) frame.recycle()
        val bitmap = if (options.scale == Scale.FILL) {
            val cropWidth = min(width, scaled.width)
            val cropHeight = min(height, scaled.height)
            Bitmap.createBitmap(
                scaled, (scaled.width - cropWidth) / 2, (scaled.height - cropHeight) / 2, cropWidth, cropHeight
            )
        } else {
            scaled
        }
        if (bitmap !== scaled) scaled.recycle()
        currentCoroutineContext().ensureActive()
        if (allowed && options.diskCachePolicy.writeEnabled) {
            val bytes = ByteArrayOutputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                it.toByteArray()
            }
            currentCoroutineContext().ensureActive()
            // A file replaced while decoding must not populate the old revision's cache entry.
            if (isVideoThumbnailSourceCurrent(attributes) { path.readAttributes(BasicFileAttributes::class.java) }) {
                cache.write(key, true, bytes)
            }
        }
        result(bitmap)
    } ?: error("Video thumbnail timed out")

    private fun result(bitmap: Bitmap) =
        DrawableResult(bitmap.toDrawable(options.context.resources), true, DataSource.DISK)

    companion object {
        private val work = VideoThumbnailWork()
        private val cache by lazy { VideoThumbnailCache(File(application.cacheDir, "video_thumbnails")) }
    }
}

internal fun videoThumbnailSize(frameWidth: Int, frameHeight: Int, width: Int, height: Int, scale: Scale): Pair<Int, Int> {
    val widthScale = width.toDouble() / frameWidth
    val heightScale = height.toDouble() / frameHeight
    val multiplier = (if (scale == Scale.FILL) max(widthScale, heightScale) else min(widthScale, heightScale))
        .coerceAtMost(1.0)
    return (frameWidth * multiplier).roundToInt().coerceAtLeast(1) to
        (frameHeight * multiplier).roundToInt().coerceAtLeast(1)
}

/** Runs inside the worker, which retains its decode permit until the blocking call returns. */
private suspend fun <T> withSignal(block: (CancellationSignal) -> T): T =
    suspendCancellableCoroutine { continuation ->
        val signal = CancellationSignal()
        continuation.invokeOnCancellation { signal.cancel() }
        try {
            signal.throwIfCanceled()
            continuation.resume(block(signal))
        } catch (e: Exception) {
            continuation.resumeWithException(e)
        }
    }
