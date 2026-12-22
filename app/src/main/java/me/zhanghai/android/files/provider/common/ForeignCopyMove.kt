/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.AtomicMoveNotSupportedException
import java8.nio.file.CopyOption
import java8.nio.file.FileAlreadyExistsException
import java8.nio.file.FileSystemException
import java8.nio.file.LinkOption
import java8.nio.file.NoSuchFileException
import java8.nio.file.Path
import java8.nio.file.StandardCopyOption
import java8.nio.file.StandardOpenOption
import java8.nio.file.attribute.BasicFileAttributeView
import java8.nio.file.attribute.BasicFileAttributes
import java8.nio.file.attribute.FileTime
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.ThreadLocalRandom

internal object ForeignCopyMove {
    @Throws(IOException::class)
    fun copy(source: Path, target: Path, vararg options: CopyOption) {
        val copyOptions = options.toCopyOptions()
        if (copyOptions.atomicMove) {
            throw UnsupportedOperationException(StandardCopyOption.ATOMIC_MOVE.toString())
        }
        val linkOptions = if (copyOptions.noFollowLinks) {
            arrayOf(LinkOption.NOFOLLOW_LINKS)
        } else {
            emptyArray()
        }
        val sourceAttributes = source.readAttributes(BasicFileAttributes::class.java, *linkOptions)
        if (!(sourceAttributes.isRegularFile || sourceAttributes.isDirectory
                || sourceAttributes.isSymbolicLink)) {
            throw IOException("Cannot copy special file to foreign provider")
        }
        if (!copyOptions.replaceExisting && target.exists(LinkOption.NOFOLLOW_LINKS)) {
            throw FileAlreadyExistsException(source.toString(), target.toString(), null)
        }
        when {
            sourceAttributes.isRegularFile -> {
                val openOptions = if (copyOptions.noFollowLinks) {
                    arrayOf(LinkOption.NOFOLLOW_LINKS)
                } else {
                    emptyArray()
                }
                if (target.exists(LinkOption.NOFOLLOW_LINKS)) {
                    val targetAttributes = target.readAttributes(
                        BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS
                    )
                    if (targetAttributes.isDirectory) {
                        throw FileSystemException(
                            source.toString(), target.toString(),
                            "Cannot replace a directory with a file"
                        )
                    }
                    if (!copyOptions.replaceExisting) {
                        throw FileAlreadyExistsException(
                            source.toString(), target.toString(), null
                        )
                    }
                }
                copyRegularFileToPart(source, target, openOptions, copyOptions)
            }
            sourceAttributes.isDirectory -> {
                if (copyOptions.replaceExisting && target.exists(LinkOption.NOFOLLOW_LINKS)) {
                    val targetAttributes = target.readAttributes(
                        BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS
                    )
                    if (!targetAttributes.isDirectory) {
                        throw FileSystemException(
                            source.toString(), target.toString(),
                            "Cannot replace a directory with a file"
                        )
                    }
                    target.deleteIfExists()
                }
                target.createDirectory()
                copyOptions.progressListener?.invoke(sourceAttributes.size())
            }
            sourceAttributes.isSymbolicLink -> {
                val sourceTarget = source.readSymbolicLink()
                try {
                    // Might throw UnsupportedOperationException, so we cannot delete beforehand.
                    target.createSymbolicLink(sourceTarget)
                } catch (e: FileAlreadyExistsException) {
                    if (!copyOptions.replaceExisting) {
                        throw e
                    }
                    target.deleteIfExists()
                    target.createSymbolicLink(sourceTarget)
                }
                copyOptions.progressListener?.invoke(sourceAttributes.size())
            }
            else -> throw AssertionError()
        }
        // We don't take error when copying attribute fatal, so errors will only be logged from
        // now on.
        val targetAttributeView = target.getFileAttributeView(BasicFileAttributeView::class.java)!!
        val lastModifiedTime = sourceAttributes.lastModifiedTime()
            .takeIf { it != FileTime::class.EPOCH }
        val lastAccessTime = if (copyOptions.copyAttributes) {
            sourceAttributes.lastAccessTime().takeIf { it != FileTime::class.EPOCH }
        } else {
            null
        }
        val creationTime = if (copyOptions.copyAttributes) {
            sourceAttributes.creationTime().takeIf { it != FileTime::class.EPOCH }
        } else {
            null
        }
        try {
            targetAttributeView.setTimes(lastModifiedTime, lastAccessTime, creationTime)
        } catch (e: IOException) {
            e.printStackTrace()
        } catch (e: UnsupportedOperationException) {
            e.printStackTrace()
        }
    }

    @Throws(IOException::class)
    fun move(source: Path, target: Path, vararg options: CopyOption) {
        val copyOptions = options.toCopyOptions()
        if (copyOptions.atomicMove) {
            throw AtomicMoveNotSupportedException(
                source.toString(), target.toString(),
                "Cannot move file atomically to foreign provider"
            )
        }
        val optionsForCopy = if (copyOptions.copyAttributes && copyOptions.noFollowLinks) {
            options
        } else {
            CopyOptions(
                copyOptions.replaceExisting, true, false, true, copyOptions.progressIntervalMillis,
                copyOptions.progressListener
            ).toArray()
        }
        copy(source, target, *optionsForCopy)
        try {
            source.delete()
        } catch (e: IOException) {
            if (e !is NoSuchFileException) {
                try {
                    target.delete()
                } catch (e2: IOException) {
                    e.addSuppressed(e2)
                } catch (e2: UnsupportedOperationException) {
                    e.addSuppressed(e2)
                }
            }
            throw e
        } catch (e: UnsupportedOperationException) {
            try {
                target.delete()
            } catch (e2: IOException) {
                e.addSuppressed(e2)
            } catch (e2: UnsupportedOperationException) {
                e.addSuppressed(e2)
            }
            throw e
        }
    }

    @Throws(IOException::class)
    private fun copyRegularFileToPart(
        source: Path,
        target: Path,
        openOptions: Array<LinkOption>,
        copyOptions: CopyOptions
    ) {
        var lastExists: FileAlreadyExistsException? = null
        repeat(8) { attempt ->
            val dest = when {
                !copyOptions.replaceExisting -> target
                attempt == 0 -> partFile(target)
                else -> uniquePartFile(target)
            }
            // The part file's record; null when writing the target itself.
            val journalPath = if (copyOptions.replaceExisting) dest.toJournalString() else null
            if (journalPath != null) {
                // A name that is taken is not this copy's part file: it must never get a record, or
                // a kill right after would let the cleanup delete a file Ordo did not create.
                if (dest.exists(LinkOption.NOFOLLOW_LINKS)) {
                    lastExists = FileAlreadyExistsException(dest.toString())
                    return@repeat
                }
                partFileJournal?.record(journalPath)
            }
            var created = false
            var copied = false
            try {
                source.newInputStream(*openOptions).use { inputStream ->
                    val outputStream = dest.newOutputStream(
                        StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE
                    )
                    created = true
                    try {
                        inputStream.copyTo(
                            outputStream, copyOptions.progressIntervalMillis,
                            copyOptions.progressListener
                        )
                    } finally {
                        outputStream.close()
                    }
                    // Only after close: network streams report a failed upload there.
                    copied = true
                }
                if (copyOptions.replaceExisting) {
                    replaceWithPart(dest, target, true)
                }
                return
            } catch (e: FileAlreadyExistsException) {
                if (!created) {
                    if (!copyOptions.replaceExisting) {
                        throw e
                    }
                    lastExists = e
                    return@repeat
                }
                throw e
            } finally {
                if (created && !copied) {
                    deleteQuietly(dest)
                }
                if (journalPath != null) {
                    partFileJournal?.forget(journalPath)
                }
            }
        }
        throw lastExists ?: IOException("Cannot create a temporary copy next to $target")
    }

    private const val NAME_MAX = 255

    internal fun partFile(target: Path): Path = sidecarFile(target, "part", null)

    internal fun uniquePartFile(target: Path): Path =
        sidecarFile(target, "part", uniqueSidecarId())

    internal fun isPartFileName(name: String): Boolean =
        (name.startsWith(".") && name.endsWith(".ordo-part")
            && name.length > ".ordo-part".length + 1)
            || (name.startsWith(".ordo-part-") && name.length > ".ordo-part-".length)

    internal fun backupFile(target: Path): Path = sidecarFile(target, "bak", null)

    internal fun uniqueBackupFile(target: Path): Path =
        sidecarFile(target, "bak", uniqueSidecarId())

    private fun uniqueSidecarId(): String =
        Integer.toHexString(ThreadLocalRandom.current().nextInt())

    private fun sidecarFile(target: Path, kind: String, id: String?): Path {
        val name = target.fileName?.toString()
            ?: throw IOException("Cannot copy to $target without a file name")
        val suffix = if (id != null) ".ordo-$kind-$id" else ".ordo-$kind"
        val longName = ".$name$suffix"
        if (longName.toByteArray(Charsets.UTF_8).size <= NAME_MAX) {
            return target.resolveSibling(longName)
        }
        return target.resolveSibling(".ordo-$kind-${id ?: Integer.toHexString(name.hashCode())}")
    }

    /**
     * Copies over the existing non-directory [target] of a network provider: its own [copy] writes a new
     * part file next to the target, which replaces the target only once it is complete.
     */
    @Throws(IOException::class)
    fun copyReplacing(target: Path, copyOptions: CopyOptions, copy: (Path, CopyOptions) -> Unit) {
        val part = uniquePartFile(target)
        // A name that is taken is not this copy's part file and must never be recorded or deleted.
        if (part.exists(LinkOption.NOFOLLOW_LINKS)) {
            throw FileAlreadyExistsException(part.toString())
        }
        val journalPath = part.toJournalString()
        partFileJournal?.record(journalPath)
        try {
            try {
                copy(
                    part, CopyOptions(
                        false, copyOptions.copyAttributes, false, copyOptions.noFollowLinks,
                        copyOptions.progressIntervalMillis, copyOptions.progressListener
                    )
                )
            } catch (e: Exception) {
                deleteQuietly(part, e)
                throw e
            }
            replaceWithPart(part, target, true)
        } finally {
            partFileJournal?.forget(journalPath)
        }
    }

    /**
     * Moves [source] over the existing non-directory [target] of the same provider. The target is renamed
     * aside first and only deleted once the source is in its place; without renames the source is copied
     * through a part file instead.
     */
    @Throws(IOException::class)
    fun moveReplacing(source: Path, target: Path, sourceSize: Long, copyOptions: CopyOptions) {
        try {
            replaceWithPart(source, target, true, false)
            copyOptions.progressListener?.invoke(sourceSize)
            return
        } catch (e: IOException) {
            if (copyOptions.atomicMove || e is InterruptedIOException) {
                throw e
            }
        }
        move(source, target, *copyOptions.toArray())
    }

    private fun replaceWithPart(
        temp: Path,
        target: Path,
        replaceExisting: Boolean,
        deleteTempOnFailure: Boolean = true
    ) {
        if (!replaceExisting) {
            try {
                moveWithoutReplace(temp, target)
            } catch (e: Exception) {
                if (deleteTempOnFailure) deleteQuietly(temp, e)
                throw e
            }
            return
        }
        var backup = backupFile(target)
        val targetExisted = try {
            target.exists(LinkOption.NOFOLLOW_LINKS)
        } catch (e: IOException) {
            true
        } catch (e: UnsupportedOperationException) {
            true
        }
        if (targetExisted) {
            var lastExists: FileAlreadyExistsException? = null
            for (attempt in 0 until 8) {
                backup = if (attempt == 0) backupFile(target) else uniqueBackupFile(target)
                try {
                    moveWithoutReplace(target, backup)
                    lastExists = null
                    break
                } catch (e: FileAlreadyExistsException) {
                    lastExists = e
                } catch (e: Exception) {
                    if (deleteTempOnFailure) deleteQuietly(temp, e)
                    throw e
                }
            }
            lastExists?.let {
                if (deleteTempOnFailure) deleteQuietly(temp, it)
                throw it
            }
        }
        try {
            moveWithoutReplace(temp, target)
        } catch (e: Exception) {
            if (targetExisted) {
                try {
                    moveWithoutReplace(backup, target)
                } catch (e2: Exception) {
                    e.addSuppressed(e2)
                    throw e
                }
            }
            if (deleteTempOnFailure) deleteQuietly(temp, e)
            throw e
        }
        try {
            backup.deleteIfExists()
        } catch (e: IOException) {
            e.printStackTrace()
        } catch (e: UnsupportedOperationException) {
            e.printStackTrace()
        }
    }

    private fun moveWithoutReplace(source: Path, target: Path) {
        try {
            source.moveTo(target, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: AtomicMoveNotSupportedException) {
            source.moveTo(target)
        } catch (e: UnsupportedOperationException) {
            source.moveTo(target)
        }
    }

    private fun deleteQuietly(path: Path, cause: Exception? = null) {
        try {
            path.deleteIfExists()
        } catch (e: IOException) {
            cause?.addSuppressed(e) ?: e.printStackTrace()
        } catch (e: UnsupportedOperationException) {
            cause?.addSuppressed(e) ?: e.printStackTrace()
        }
    }
}
