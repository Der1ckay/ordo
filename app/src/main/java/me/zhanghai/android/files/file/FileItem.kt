/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.file

import android.os.Parcelable
import androidx.annotation.WorkerThread
import java8.nio.file.LinkOption
import java8.nio.file.Path
import java8.nio.file.attribute.BasicFileAttributes
import kotlinx.parcelize.IgnoredOnParcel
import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.WriteWith
import me.zhanghai.android.files.filelist.getCollationKeyForFileName
import me.zhanghai.android.files.filelist.name
import me.zhanghai.android.files.provider.common.AndroidFileTypeDetector
import me.zhanghai.android.files.provider.common.isHidden
import me.zhanghai.android.files.provider.common.readAttributes
import me.zhanghai.android.files.provider.common.readSymbolicLinkByteString
import me.zhanghai.android.files.provider.linux.RootCheckMemo
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.util.ParcelableParceler
import java.io.IOException
import java.text.CollationKey
import java.text.Collator
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors

@Parcelize
data class FileItem(
    val path: @WriteWith<ParcelableParceler> Path,
    val nameCollationKey: @WriteWith<ParcelableParceler> CollationKey,
    val attributesNoFollowLinks: @WriteWith<ParcelableParceler> BasicFileAttributes,
    val symbolicLinkTarget: String?,
    private val symbolicLinkTargetAttributes: @WriteWith<ParcelableParceler> BasicFileAttributes?,
    val isHidden: Boolean,
    val mimeType: MimeType
) : Parcelable {
    val attributes: BasicFileAttributes
        get() = symbolicLinkTargetAttributes ?: attributesNoFollowLinks

    /** Names starting with "." or "#" sort after the others. Kept here because sorting asks for it on every comparison. */
    @IgnoredOnParcel
    val isNameUnimportant: Boolean = name.let { it.startsWith(".") || it.startsWith("#") }

    /**
     * Whether a list item for [other] looks the same as one for this file. Not [equals]: attributes have none, so
     * two reads of an unchanged file are never equal.
     */
    fun showsSameAs(other: FileItem): Boolean =
        this === other || (
            path == other.path && mimeType == other.mimeType && isHidden == other.isHidden &&
                symbolicLinkTarget == other.symbolicLinkTarget &&
                attributesNoFollowLinks.showSameAs(other.attributesNoFollowLinks) &&
                attributes.showSameAs(other.attributes)
            )

    private fun BasicFileAttributes.showSameAs(other: BasicFileAttributes): Boolean =
        this === other || (
            size() == other.size() && lastModifiedTime() == other.lastModifiedTime() &&
                isDirectory == other.isDirectory && isSymbolicLink == other.isSymbolicLink &&
                fileKey() == other.fileKey()
            )

    val isSymbolicLinkBroken: Boolean
        get() {
            check(attributesNoFollowLinks.isSymbolicLink) { "Not a symbolic link" }
            return symbolicLinkTargetAttributes == null
        }
}

@WorkerThread
@Throws(IOException::class)
fun Path.loadFileItem(collator: Collator = Collator.getInstance()): FileItem {
    val nameCollationKey = collator.getCollationKeyForFileName(name)
    val attributes = readAttributes(BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
    val isHidden = isHidden
    if (!attributes.isSymbolicLink) {
        val mimeType = AndroidFileTypeDetector.getMimeType(this, attributes).asMimeType()
        return FileItem(this, nameCollationKey, attributes, null, null, isHidden, mimeType)
    }
    val symbolicLinkTarget = readSymbolicLinkByteString().toString()
    val symbolicLinkTargetAttributes = try {
        readAttributes(BasicFileAttributes::class.java)
    } catch (e: IOException) {
        e.printStackTrace()
        null
    }
    val mimeType = AndroidFileTypeDetector.getMimeType(
        this, symbolicLinkTargetAttributes ?: attributes
    ).asMimeType()
    return FileItem(
        this, nameCollationKey, attributes, symbolicLinkTarget, symbolicLinkTargetAttributes,
        isHidden, mimeType
    )
}

private val loadExecutor = Executors.newFixedThreadPool(
    Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
) { runnable -> Thread(runnable, "FileItemLoader").apply { isDaemon = true } }

private const val LOAD_CHUNK_SIZE = 64

/**
 * Loads the files on several threads and keeps their order. Reading a file's attributes is a handful of system calls,
 * which is what makes a folder or category with thousands of files slow to open on one thread. A file that cannot be
 * read is passed to [onError] and left out.
 *
 * @throws InterruptedException if the calling thread is interrupted; the remaining work is cancelled.
 */
@WorkerThread
@Throws(InterruptedException::class)
fun List<Path>.loadFileItems(onError: (Path, Exception) -> Unit = { _, _ -> }): List<FileItem> {
    // Only local files: a server connection or an archive is not meant to be read from several threads at once.
    if (size <= LOAD_CHUNK_SIZE || !first().isLinuxPath) {
        return RootCheckMemo.use {
            mapNotNull { path ->
                if (Thread.currentThread().isInterrupted) throw InterruptedException()
                try { path.loadFileItem() } catch (e: Exception) { onError(path, e); null }
            }
        }
    }
    val futures = chunked(LOAD_CHUNK_SIZE).map { chunk ->
        loadExecutor.submit<List<Any>> {
            // A Collator is not safe to share between threads, and getting one copies it: one per chunk.
            val collator = Collator.getInstance()
            RootCheckMemo.use {
                chunk.map { path ->
                    if (Thread.currentThread().isInterrupted) throw InterruptedException()
                    try { path.loadFileItem(collator) } catch (e: Exception) { path to e }
                }
            }
        }
    }
    try {
        val files = ArrayList<FileItem>(size)
        for (future in futures) {
            for (result in future.get()) {
                if (result is FileItem) {
                    files += result
                } else {
                    @Suppress("UNCHECKED_CAST")
                    (result as Pair<Path, Exception>).let { onError(it.first, it.second) }
                }
            }
        }
        return files
    } catch (e: ExecutionException) {
        futures.forEach { it.cancel(true) }
        throw (e.cause as? InterruptedException) ?: e
    } catch (e: InterruptedException) {
        futures.forEach { it.cancel(true) }
        throw e
    }
}

/** Whether both lists would show the same items in the same order. */
fun List<FileItem>.showsSameAs(other: List<FileItem>): Boolean =
    size == other.size && indices.all { this[it].showsSameAs(other[it]) }
