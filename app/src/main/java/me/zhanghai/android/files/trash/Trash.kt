/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.trash

import android.os.Environment
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Properties
import java.util.UUID
import androidx.core.content.edit
import java8.nio.file.LinkOption
import java8.nio.file.Path
import java8.nio.file.Paths
import java8.nio.file.StandardCopyOption
import me.zhanghai.android.files.app.defaultSharedPreferences
import me.zhanghai.android.files.provider.common.moveTo
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.settings.FolderColors
import me.zhanghai.android.files.util.valueCompat

class TrashEntry(
    val id: String,
    val root: String,
    val originalPath: String,
    val deletedAt: Long
) {
    val file: File
        get() = File(Trash.filesDir(root), id)

    val infoFile: File
        get() = File(Trash.infoDir(root), id + Trash.INFO_SUFFIX)

    /** Bytes of all files inside; a folder's own length() is only its inode size. */
    val size: Long
        get() = file.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    val name: String
        get() = originalPath.substringAfterLast('/')
}

/** What a delete question offers. */
enum class DeleteOffer { TRASH, TRASH_OR_PERMANENT, PERMANENT }

/**
 * The one decision behind every delete question that can use the trash (file list, viewers). What can't go to the
 * trash is always deleted permanently, whatever the setting says: otherwise it could not be deleted at all.
 */
fun deleteOffer(trashEnabled: Boolean, canTrash: Boolean, offerPermanent: Boolean): DeleteOffer = when {
    !trashEnabled || !canTrash -> DeleteOffer.PERMANENT
    offerPermanent -> DeleteOffer.TRASH_OR_PERMANENT
    else -> DeleteOffer.TRASH
}

object Trash {
    const val DIRECTORY_NAME = ".OrdoTrash"
    const val INFO_SUFFIX = ".info"
    private const val KEY_PATH = "path"
    private const val KEY_DELETED_AT = "deletedAt"
    private val PROTECTED_DIRECTORIES =
        listOf(DIRECTORY_NAME, "Android/data", "Android/obb", "Android/media")
    private val ROOT_REGEX = Regex(
        "^(/storage/emulated/\\d+|/storage/(?!emulated/|self/)[^/]+)/.+", RegexOption.DOT_MATCHES_ALL
    )

    private val PRIMARY_ALIASES = listOf("/sdcard", "/mnt/sdcard", "/storage/self/primary")

    val isEnabled: Boolean
        get() = Settings.TRASH_ENABLED.valueCompat

    // Only shared storage volumes get a trash: there a rename inside the volume is always possible.
    fun rootOf(path: String): String? {
        val root = ROOT_REGEX.matchEntire(path)?.groupValues?.get(1) ?: return null
        val relative = path.substring(root.length + 1)
        // App-private folders stay out of the shared trash, so their data never becomes visible.
        // Shared storage is case-insensitive, so "android/DATA" must match too.
        val excluded = PROTECTED_DIRECTORIES.any {
            relative.equals(it, true) || relative.startsWith("$it/", true)
        }
        return if (excluded) null else root
    }

    /** Whether [path] lies in `Android/media` of a shared volume, where messengers keep the media they share. */
    fun isSharedMedia(path: String): Boolean {
        val root = ROOT_REGEX.matchEntire(path)?.groupValues?.get(1) ?: return false
        return path.substring(root.length + 1).startsWith("Android/media/", true)
    }

    // Info files live on shared storage, so other apps could forge them; restore only to safe paths.
    fun isValidOriginalPath(path: String, root: String): Boolean =
        path.split('/').drop(1).none { it.isEmpty() || it == "." || it == ".." } &&
            rootOf(path) == root

    /** "/sdcard/a" as "<primaryRoot>/a". Only these fixed names are resolved, never a symlink inside a volume. */
    fun resolveAlias(path: String, primaryRoot: String): String {
        val alias = PRIMARY_ALIASES.firstOrNull { path.startsWith("$it/") } ?: return path
        return primaryRoot + path.substring(alias.length)
    }

    // A file reached through an alias of the primary volume is trashed and recorded under its real path, so
    // restoring puts it back there. An alias that does not lead to that volume on this device stays as it is.
    @Suppress("DEPRECATION")
    private fun realPath(path: Path): Path {
        val pathString = path.toString()
        val primaryRoot = Environment.getExternalStorageDirectory().path
        val resolved = resolveAlias(pathString, primaryRoot)
        if (!path.isLinuxPath || resolved == pathString) {
            return path
        }
        val alias = pathString.substring(0, pathString.length - (resolved.length - primaryRoot.length))
        val isPrimary = try {
            File(alias).canonicalPath == File(primaryRoot).canonicalPath
        } catch (e: IOException) {
            false
        }
        return if (isPrimary) path.fileSystem.getPath(resolved) else path
    }

    fun canTrash(path: Path): Boolean = path.isLinuxPath && rootOf(realPath(path).toString()) != null

    fun deleteOffer(paths: Iterable<Path>): DeleteOffer =
        deleteOffer(isEnabled, isEnabled && paths.all(::canTrash), Settings.TRASH_OFFER_PERMANENT.valueCompat)

    fun filesDir(root: String): File = File(root, "$DIRECTORY_NAME/files")

    fun infoDir(root: String): File = File(root, "$DIRECTORY_NAME/info")

    // Writes the info file first, so a crash mid-move never leaves a trashed file without origin.
    @Throws(IOException::class)
    private fun prepare(path: Path, now: Long = System.currentTimeMillis()): Path {
        val pathString = path.toString()
        val root = rootOf(pathString) ?: throw IOException("Not trashable: $pathString")
        val filesDir = filesDir(root)
        val infoDir = infoDir(root)
        if (!filesDir.isDirectory && !filesDir.mkdirs() || !infoDir.isDirectory && !infoDir.mkdirs()) {
            throw IOException("Cannot create trash in $root")
        }
        File(root, "$DIRECTORY_NAME/.nomedia").let { if (!it.exists()) it.createNewFile() }
        val id = "$now-${UUID.randomUUID().toString().take(8)}"
        FileOutputStream(File(infoDir, id + INFO_SUFFIX)).use {
            formatInfo(pathString, now).store(it, null)
            // On disk before the rename: after a power cut the file must not sit in the trash without its origin.
            it.fd.sync()
        }
        return Paths.get(File(filesDir, id).path)
    }

    /** Returns where the file now lives in the trash; its file name is the entry id. */
    @Throws(IOException::class)
    fun moveToTrash(path: Path): Path {
        val path = realPath(path)
        val trashPath = prepare(path)
        try {
            FolderColors.duringFileOperation {
                path.moveTo(trashPath, LinkOption.NOFOLLOW_LINKS, StandardCopyOption.ATOMIC_MOVE)
                FolderColors.move(path, trashPath)
            }
            return trashPath
        } catch (e: IOException) {
            File(infoDir(rootOf(path.toString())!!), trashPath.fileName.toString() + INFO_SUFFIX)
                .delete()
            throw e
        }
    }

    fun formatInfo(originalPath: String, deletedAt: Long): Properties =
        Properties().apply {
            setProperty(KEY_PATH, originalPath)
            setProperty(KEY_DELETED_AT, deletedAt.toString())
        }

    fun parseInfo(id: String, root: String, properties: Properties): TrashEntry? {
        // The id comes from a file name another app may have chosen: "...info", "..info" or ".info" would make the
        // entry a trash folder itself, and a purge or delete would take every trashed file with it.
        if (id.isEmpty() || id == "." || id == "..") return null
        val path = properties.getProperty(KEY_PATH)?.takeIf { isValidOriginalPath(it, root) }
            ?: return null
        val deletedAt = properties.getProperty(KEY_DELETED_AT)?.toLongOrNull() ?: return null
        return TrashEntry(id, root, path, deletedAt)
    }

    @Suppress("DEPRECATION")
    fun roots(): List<String> {
        val roots = mutableListOf(Environment.getExternalStorageDirectory().path)
        File("/storage").listFiles()?.forEach {
            if (it.name != "emulated" && it.name != "self" && it.isDirectory) {
                roots += it.path
            }
        }
        return roots
    }

    // Info files can be forged or corrupt; Properties.load() throws IllegalArgumentException on a bad \u escape.
    fun readInfo(infoFile: File): Properties? =
        try {
            Properties().also { properties -> infoFile.inputStream().use { properties.load(it) } }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }

    fun entries(): List<TrashEntry> = roots().flatMap { entriesIn(it) }.sortedByDescending { it.deletedAt }

    private fun entriesIn(root: String): List<TrashEntry> =
        infoDir(root).listFiles()?.mapNotNull { infoFile ->
            if (!infoFile.name.endsWith(INFO_SUFFIX)) {
                return@mapNotNull null
            }
            val id = infoFile.name.removeSuffix(INFO_SUFFIX)
            val properties = readInfo(infoFile) ?: return@mapNotNull null
            parseInfo(id, root, properties)?.takeIf { it.file.exists() }
        } ?: emptyList()

    data class Summary(val count: Int, val size: Long)

    /**
     * Count and size of all entries for the home screen. Reading every entry costs about 1 ms each on shared storage
     * (14 s for 15,000), so each root's result is kept with its info folder's mtime and read again only after an entry
     * came or went there (any trash, restore or delete renames or removes a file in that folder).
     */
    fun summary(now: Long = System.currentTimeMillis()): Summary =
        roots().map { root ->
            val mtime = infoDir(root).lastModified()
            if (mtime == 0L) return@map Summary(0, 0)
            val key = SUMMARY_KEY_PREFIX + root
            parseSummary(defaultSharedPreferences.getString(key, null), mtime) ?: entriesIn(root).let { entries ->
                Summary(entries.size, entries.sumOf { it.size }).also {
                    // A change within the same mtime tick (FAT: 2 s) would not change the key: an mtime that recent
                    // is not trusted, and the next call reads the entries again.
                    if (now - mtime > SUMMARY_MTIME_TICK_MILLIS) {
                        defaultSharedPreferences.edit { putString(key, formatSummary(it, mtime)) }
                    }
                }
            }
        }.fold(Summary(0, 0)) { a, b -> Summary(a.count + b.count, a.size + b.size) }

    fun formatSummary(summary: Summary, mtime: Long): String = "$mtime:${summary.count}:${summary.size}"

    /** The stored summary when it belongs to [mtime], else null. */
    fun parseSummary(stored: String?, mtime: Long): Summary? {
        val parts = stored?.split(':')?.takeIf { it.size == 3 } ?: return null
        if (parts[0].toLongOrNull() != mtime) return null
        val count = parts[1].toIntOrNull() ?: return null
        val size = parts[2].toLongOrNull() ?: return null
        return Summary(count, size)
    }

    private const val SUMMARY_KEY_PREFIX = "trash_summary_"
    private const val SUMMARY_MTIME_TICK_MILLIS = 2_000L

    fun restoreTarget(originalPath: String, exists: (String) -> Boolean): String {
        if (!exists(originalPath)) {
            return originalPath
        }
        val directory = originalPath.substringBeforeLast('/')
        val name = originalPath.substringAfterLast('/')
        val dotIndex = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        val baseName = name.substring(0, dotIndex)
        val extension = name.substring(dotIndex)
        var number = 1
        while (true) {
            val candidate = "$directory/$baseName ($number)$extension"
            if (!exists(candidate)) {
                return candidate
            }
            ++number
        }
    }

    fun isExpired(entry: TrashEntry, retentionDays: Int, now: Long): Boolean =
        retentionDays > 0 && now - entry.deletedAt > retentionDays * 24L * 60 * 60 * 1000

    /** Held while an entry is purged or restored, so a restore never gets a folder the purge has half deleted. */
    val entryLock = Any()

    // Runs on app start in background; deletes entries older than the retention setting.
    fun purgeExpired(now: Long = System.currentTimeMillis()) {
        val retentionDays = Settings.TRASH_RETENTION_DAYS.valueCompat.toIntOrNull() ?: return
        for (entry in entries()) {
            if (isExpired(entry, retentionDays, now)) {
                synchronized(entryLock) {
                    // Restored meanwhile: nothing of it is left here to delete.
                    if (entry.file.exists() && entry.file.deleteRecursively()) {
                        FolderColors.delete(Paths.get(entry.file.path))
                        entry.infoFile.delete()
                    }
                }
            }
        }
    }
}
