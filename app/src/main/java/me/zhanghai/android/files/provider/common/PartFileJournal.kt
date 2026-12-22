/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.Files
import java8.nio.file.LinkOption
import java8.nio.file.NoSuchFileException
import java8.nio.file.Path
import java8.nio.file.Paths
import java8.nio.file.attribute.BasicFileAttributes
import android.os.Process
import android.os.SystemClock
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.provider.root.isRunningAsRoot
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI

/**
 * Remembers the part files of copies in progress, so the ones a killed process left behind can be
 * deleted later. A copy records its part file before creating it and forgets it when it ends.
 * One record per line in [file]: an absolute Linux path, or the URI of a path elsewhere.
 */
internal class PartFileJournal(private val file: File) {
    // What copies of this process are writing now; the cleanup never touches these.
    private val live = mutableListOf<String>()

    /** Call before the part file is created. */
    @Synchronized
    fun record(path: String) {
        // A line break would split the record into two other paths, and a name that is not valid text comes back
        // from the record as another name: such a part file gets no record and is not cleaned up.
        if ('\n' in path || '\r' in path || '\uFFFD' in path) {
            return
        }
        live += path
        try {
            write(read() + path)
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    /** Call when the part file is gone: renamed over its target, or deleted. */
    @Synchronized
    fun forget(path: String) {
        if (!live.remove(path) || path in live) {
            return
        }
        try {
            write(read() - path)
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    /**
     * Deletes the recorded part files that no copy of this process is writing. [exists] returns null
     * when it cannot tell now (storage not mounted, server unreachable): that record stays for a later
     * run, as does one whose [delete] fails. Nothing is deleted unless [fileName] is a part file name.
     *
     * [lastModified] guards what [live] cannot see: the same file under another spelling (/sdcard/…, a file: URI)
     * and copies of the root process. A file changed since this process started ([startedAt]) is being written by
     * someone, not left behind by a killed process: it stays, and so does its record.
     */
    fun cleanUp(
        startedAt: Long,
        fileName: (String) -> String?,
        exists: (String) -> Boolean?,
        lastModified: (String) -> Long?,
        delete: (String) -> Unit
    ) {
        for (path in synchronized(this) { read() - live }) {
            val isPartFile = fileName(path)?.let { ForeignCopyMove.isPartFileName(it) } ?: false
            // Outside the lock: this may wait for a network timeout.
            val exists = if (isPartFile) exists(path) else false
            synchronized(this) {
                // A copy may have recorded the same path since; record() runs before the file is
                // created, so under this lock the file is either not live or not ours to delete.
                if (path in live || exists == null) {
                    return@synchronized
                }
                try {
                    if (exists) {
                        // Two seconds: file systems such as FAT keep times that coarse.
                        val modified = lastModified(path)
                        if (modified == null || modified > startedAt - 2000) {
                            return@synchronized
                        }
                        delete(path)
                    }
                    write(read() - path)
                } catch (e: IOException) {
                    e.printStackTrace()
                }
            }
        }
    }

    private fun read(): Set<String> =
        try {
            file.readLines().filterTo(linkedSetOf()) { it.isNotEmpty() }
        } catch (e: IOException) {
            emptySet()
        }

    // Written whole and renamed, so a kill in between cannot leave half a path as a record. No fsync: a killed
    // process loses nothing the system already holds, and after a power cut the worst case is one part file that
    // stays, which is cheaper than a disk flush for every replaced file of a large copy.
    @Throws(IOException::class)
    private fun write(paths: Set<String>) {
        val temp = File(file.path + ".new")
        FileOutputStream(temp).use {
            it.write(paths.joinToString("") { path -> "$path\n" }.toByteArray())
        }
        if (!temp.renameTo(file)) {
            throw IOException("Cannot rename $temp to $file")
        }
    }
}

/** Null in the root process, which has no app storage: its copies are not recorded. */
internal val partFileJournal: PartFileJournal? by lazy {
    if (isRunningAsRoot) {
        null
    } else {
        PartFileJournal(File(application.noBackupFilesDir, "part-files"))
    }
}

/**
 * How a part file is recorded: a local file always by its plain path, so the copies that reach it through
 * different code record the same text.
 */
internal fun Path.toJournalString(): String = if (isLinuxPath) toString() else toUri().toString()

// When this process started, as a wall-clock time: what a file's modification time is compared with.
private val processStartedAt: Long
    get() = System.currentTimeMillis() - (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime())

private fun String.toJournalPath(): Path =
    if (startsWith("/")) Paths.get(this) else Paths.get(URI.create(this))

@Throws(IOException::class)
private fun Path.isThere(): Boolean =
    try {
        Files.readAttributes(this, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        true
    } catch (e: NoSuchFileException) {
        false
    }

/** Deletes the part files that copies of an earlier, killed process left behind. May block on I/O. */
internal fun cleanUpLeftOverPartFiles() {
    partFileJournal?.cleanUp(
        processStartedAt,
        // shortcut: a record that cannot be resolved (server removed for good) is kept and retried
        // on every start; add an expiry if such records ever pile up.
        { runCatching { it.toJournalPath().fileName?.toString() }.getOrNull() ?: "" },
        {
            try {
                val path = it.toJournalPath()
                when {
                    path.isThere() -> true
                    // Gone, but only if its folder is there: an unmounted card has neither.
                    path.parent?.isThere() == true -> false
                    else -> null
                }
            } catch (e: Exception) {
                null
            }
        },
        {
            try {
                Files.readAttributes(it.toJournalPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                    .lastModifiedTime().toMillis()
            } catch (e: Exception) {
                null
            }
        },
        { Files.delete(it.toJournalPath()) }
    )
}
