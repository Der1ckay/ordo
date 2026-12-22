/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.analysis

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import me.zhanghai.android.files.trash.Trash

class ScannedFile(val path: String, val size: Long, val lastModified: Long) {
    val name: String
        get() = path.substringAfterLast('/')

    // Hidden files are mostly app caches and indexes; never suggest them for deletion.
    val isHidden: Boolean
        get() = path.contains("/.")
}

class DuplicateGroup(val files: List<ScannedFile>) {
    val wastedSize: Long
        get() = files.drop(1).sumOf { it.size }
}

class FolderSize(val path: String, val size: Long)

/**
 * What a running scan knows so far. [kinds] are bytes per [StorageInsights.KINDS] entry and [folder] is where the
 * walk is, relative to the storage. [compared] is the share of duplicate candidates checked, below 0 while the
 * walk is still running. [overall] is the weighted progress of all phases, below 0 while it is unknown.
 */
class ScanProgress(
    val files: Int,
    val bytes: Long,
    val kinds: LongArray,
    val folder: String,
    val compared: Float = -1f,
    val overall: Float = if (compared < 0f) -1f else AnalysisProgress.comparing(compared)
)

/** The walk is cheaper than reading duplicate candidates again, so hashing owns most of the visible progress. */
object AnalysisProgress {
    const val WALK_WEIGHT = 0.3f
    const val COMPARE_WEIGHT = 1f - WALK_WEIGHT

    fun bytes(hashed: Long, total: Long): Float =
        if (total <= 0L) 1f else (hashed.toDouble() / total).toFloat().coerceIn(0f, 1f)

    fun comparing(compared: Float): Float =
        (WALK_WEIGHT + COMPARE_WEIGHT * compared.coerceIn(0f, 1f)).coerceIn(0f, 1f)
}

object StorageAnalysis {
    const val LARGE_FILE_SIZE = 50L * 1024 * 1024
    const val OLD_FILE_DAYS = 180
    private const val PARTIAL_HASH_SIZE = 64 * 1024
    private const val PROGRESS_INTERVAL_NANOS = 50_000_000L
    private const val HASH_PROGRESS_INTERVAL_NANOS = 150_000_000L
    private const val MAX_PROGRESS_STEP = 0.08f
    private val STANDARD_FOLDERS = listOf("Alarms", "Audiobooks", "DCIM", "Documents", "Download", "Movies", "Music",
        "Notifications", "Pictures", "Podcasts", "Recordings", "Ringtones")

    // Walks the volume with java.io.File; unreadable folders (e.g. Android/data on 11+) are skipped.
    // Progress is reported by the clock, so the screen moves evenly on a fast and on a slow storage.
    // Empty folders worth offering (see [isJunkFolder]) go to [emptyFolders], with size 0.
    fun scan(
        root: File, isCancelled: () -> Boolean, emptyFolders: MutableList<ScannedFile> = ArrayList(),
        onProgress: (ScanProgress) -> Unit
    ): List<ScannedFile> {
        val files = mutableListOf<ScannedFile>()
        val trash = File(root, Trash.DIRECTORY_NAME)
        val kinds = LongArray(StorageInsights.KINDS.size)
        var bytes = 0L
        var reported = 0L
        fun report(file: File) = onProgress(
            ScanProgress(files.size, bytes, kinds.clone(), file.parent.orEmpty().removePrefix(root.path).trim('/'))
        )
        // A folder is empty when the walk leaves it right after entering it, with no second read of each folder.
        // Anything inside counts, hidden files and skipped folders too; a folder it cannot read is never empty.
        var last: File? = null
        var unreadable: File? = null
        root.walkTopDown()
            .onEnter { last = it; it != trash && !isCancelled() }
            .onFail { folder, _ -> unreadable = folder }
            .onLeave {
                if (it == last && it != unreadable && !isCancelled() &&
                    isJunkFolder(it.path.removePrefix(root.path).trim('/'))) {
                    emptyFolders += ScannedFile(it.path, 0, it.lastModified())
                }
            }
            // Checked per entry: a flat folder with many files must not keep a cancelled scan busy.
            .takeWhile { !isCancelled() }
            .forEach {
                last = it
                if (!it.isFile) return@forEach
                val size = it.length()
                files += ScannedFile(it.path, size, it.lastModified())
                bytes += size
                kinds[StorageInsights.KINDS.indexOf(StorageInsights.kindOf(it.path))] += size
                val now = System.nanoTime()
                if (now - reported >= PROGRESS_INTERVAL_NANOS) {
                    reported = now
                    report(it)
                }
            }
        // The last numbers are the real ones, whatever the clock said; a cancelled scan reports nothing more.
        if (!isCancelled()) onProgress(ScanProgress(files.size, bytes, kinds.clone(), ""))
        return files
    }

    /**
     * Whether an empty folder at [relative] (to the storage) may be offered for cleanup. Never the storage itself,
     * hidden folders, anything in Android (app data, obb, media) or the standard folders Android makes again.
     */
    fun isJunkFolder(relative: String): Boolean {
        if (relative.isEmpty() || relative.split('/').any { it.startsWith(".") }) return false
        if (relative.substringBefore('/').equals("Android", true)) return false
        return STANDARD_FOLDERS.none { it.equals(relative, true) }
    }

    /** Whether the storage root can still be listed; false once an SD card or USB drive is gone. */
    fun isReadable(root: File): Boolean = root.list() != null

    /** Whether the folder at [path] is empty right now; a missing or unreadable folder is not. */
    fun isStillEmpty(path: String): Boolean = File(path).list()?.isEmpty() == true

    /** Deletes the folder only if it is still empty: File.delete never removes a folder with something inside. */
    fun deleteIfStillEmpty(path: String): Boolean = isStillEmpty(path) && File(path).delete()

    /** Thumbnail caches in ".thumbnails" folders (DCIM/.thumbnails and the like): the gallery makes them again. */
    fun thumbnailFiles(root: String, files: List<ScannedFile>): List<ScannedFile> =
        files.filter {
            it.path.contains("/.thumbnails/", true) && !it.path.removePrefix("$root/").startsWith("Android/", true)
        }.sortedByDescending { it.size }

    fun largeFiles(files: List<ScannedFile>, minSize: Long = LARGE_FILE_SIZE): List<ScannedFile> =
        files.filter { !it.isHidden && it.size >= minSize }.sortedByDescending { it.size }

    fun oldFiles(
        files: List<ScannedFile>,
        now: Long,
        days: Int = OLD_FILE_DAYS
    ): List<ScannedFile> {
        val limit = now - days * 24L * 60 * 60 * 1000
        return files.filter { !it.isHidden && it.lastModified in 1 until limit }.sortedByDescending { it.size }
    }

    fun apkFiles(files: List<ScannedFile>): List<ScannedFile> =
        files.filter { !it.isHidden && it.name.endsWith(".apk", true) }.sortedByDescending { it.size }

    fun folderSizes(root: String, files: List<ScannedFile>): List<FolderSize> =
        files.groupBy { it.path.removePrefix("$root/").substringBefore('/', "") }
            .filterKeys { it.isNotEmpty() }
            .map { (name, files) -> FolderSize("$root/$name", files.sumOf { it.size }) }
            .sortedByDescending { it.size }

    /** What lies directly in [folder]: its subfolders with their total size, and its own files. */
    fun children(folder: String, files: List<ScannedFile>): Pair<List<FolderSize>, List<ScannedFile>> {
        val inside = files.filter { it.path.startsWith("$folder/") }
        return folderSizes(folder, inside) to inside.filter { '/' !in it.path.substring(folder.length + 1) }
    }

    // Size first, then a hash of the first 64 KiB, then a full hash, so only real candidates are read.
    fun duplicates(
        files: List<ScannedFile>,
        partialHash: ((ScannedFile) -> String?)? = null,
        fullHash: ((ScannedFile) -> String?)? = null,
        isCancelled: () -> Boolean = { false },
        /** Called with the share of bytes hashed, 0 to 1. */
        onProgress: (Float) -> Unit = {}
    ): List<DuplicateGroup> {
        val candidates = files.filter { !it.isHidden && it.size > 0 }
            .groupBy { it.size }.values.filter { it.size > 1 }
        var hashedBytes = 0L
        var reporter: HashProgress? = null
        fun addHashed(bytes: Long) {
            hashedBytes = (hashedBytes + bytes).coerceAtLeast(hashedBytes)
            reporter?.advance(hashedBytes)
        }
        fun runHash(file: ScannedFile, limit: Long, supplied: ((ScannedFile) -> String?)?): String? {
            if (isCancelled()) return null
            if (supplied != null) {
                val value = supplied(file)
                addHashed(minOf(file.size, limit))
                return value
            }
            return hash(file, limit, isCancelled, ::addHashed)
        }

        // Partial hashes are short. Finish them first so the exact amount of expensive full hashing is known.
        val partialGroups = candidates.flatMap { sameSize ->
            if (isCancelled()) emptyList()
            else sameSize.groupByNotNull { runHash(it, PARTIAL_HASH_SIZE.toLong(), partialHash) }
                .values.filter { it.size > 1 }
        }
        val fullCandidates = partialGroups.filter { it.first().size > PARTIAL_HASH_SIZE }.flatten()
        val totalHashBytes = hashedBytes + fullCandidates.sumOf { it.size }
        reporter = HashProgress(totalHashBytes, onProgress).also { it.advance(hashedBytes, force = true) }
        val groups = partialGroups
            .flatMap { samePartialHash ->
                if (isCancelled()) emptyList()
                else if (samePartialHash.first().size <= PARTIAL_HASH_SIZE) listOf(samePartialHash)
                else samePartialHash.groupByNotNull { runHash(it, Long.MAX_VALUE, fullHash) }
                    .values.filter { it.size > 1 }
            }
            .map { group -> DuplicateGroup(group.sortedByDescending { it.lastModified }) }
            .sortedByDescending { it.wastedSize }
        if (!isCancelled()) reporter?.finish()
        return groups
    }

    private class HashProgress(private val total: Long, private val onProgress: (Float) -> Unit) {
        private var last = 0f
        private var reportedAt = 0L

        init {
            onProgress(0f)
        }

        fun advance(hashed: Long, force: Boolean = false) {
            val progress = AnalysisProgress.bytes(hashed, total)
            val now = System.nanoTime()
            if (force || progress - last >= MAX_PROGRESS_STEP || now - reportedAt >= HASH_PROGRESS_INTERVAL_NANOS) {
                emitThrough(progress)
                reportedAt = now
            }
        }

        fun finish() = emitThrough(1f)

        private fun emitThrough(target: Float) {
            val bounded = target.coerceIn(last, 1f)
            while (bounded - last > MAX_PROGRESS_STEP) {
                last += MAX_PROGRESS_STEP
                onProgress(last)
            }
            if (bounded > last) {
                last = bounded
                onProgress(last)
            }
        }
    }

    fun allButNewest(groups: List<DuplicateGroup>): List<ScannedFile> =
        groups.flatMap { it.files.drop(1) }

    private fun <K> List<ScannedFile>.groupByNotNull(
        key: (ScannedFile) -> K?
    ): Map<K, List<ScannedFile>> {
        val map = LinkedHashMap<K, MutableList<ScannedFile>>()
        for (file in this) {
            val k = key(file) ?: continue
            map.getOrPut(k) { mutableListOf() } += file
        }
        return map
    }

    private fun hash(
        file: ScannedFile,
        limit: Long,
        isCancelled: () -> Boolean,
        onBytes: (Long) -> Unit
    ): String? =
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            File(file.path).inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                var remaining = limit
                while (remaining > 0 && !isCancelled()) {
                    val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    if (read < 0) {
                        break
                    }
                    digest.update(buffer, 0, read)
                    remaining -= read
                    onBytes(read.toLong())
                }
            }
            if (isCancelled()) return null
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (e: IOException) {
            null
        }
}
