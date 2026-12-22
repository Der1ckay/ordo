/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filejob

import me.zhanghai.android.files.settings.FolderColors

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.provider.DocumentsContract
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.text.format.DateUtils
import android.widget.Toast
import androidx.annotation.AnyRes
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.nio.channels.Channels
import java.nio.charset.StandardCharsets
import java8.nio.channels.FileChannel
import java8.nio.file.AccessDeniedException
import java8.nio.file.CopyOption
import java8.nio.file.DirectoryIteratorException
import java8.nio.file.FileAlreadyExistsException
import java8.nio.file.FileVisitResult
import java8.nio.file.FileVisitor
import java8.nio.file.Files
import java8.nio.file.LinkOption
import java8.nio.file.Path
import java8.nio.file.Paths
import java8.nio.file.SimpleFileVisitor
import java8.nio.file.StandardCopyOption
import java8.nio.file.StandardOpenOption
import java8.nio.file.attribute.BasicFileAttributes
import java8.nio.file.attribute.FileTime
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.runBlocking
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.BackgroundActivityStarter
import me.zhanghai.android.files.app.mainExecutor
import me.zhanghai.android.files.backup.BACKUP_VAULT_FOLDER
import me.zhanghai.android.files.backup.BackupSourceException
import me.zhanghai.android.files.backup.BackupSourceStream
import me.zhanghai.android.files.backup.BackupStatus
import me.zhanghai.android.files.backup.BackupStatusLiveData
import me.zhanghai.android.files.backup.screenStillShowsJob
import me.zhanghai.android.files.backup.RestoreDestination
import me.zhanghai.android.files.backup.RestoreDestinationState
import me.zhanghai.android.files.backup.backupEntryName
import me.zhanghai.android.files.backup.chooseRestoreDestination
import me.zhanghai.android.files.backup.deleteDocumentIfEmpty
import me.zhanghai.android.files.backup.isBackupFormatMarker
import me.zhanghai.android.files.backup.isProtectedAndroidPath
import me.zhanghai.android.files.backup.isRestorableBackupEntry
import me.zhanghai.android.files.backup.markBackupFinished
import me.zhanghai.android.files.backup.markBackupUnfinished
import me.zhanghai.android.files.backup.resolveRestoreFile
import me.zhanghai.android.files.backup.restoreEntryPath
import me.zhanghai.android.files.backup.uniqueEntryName
import me.zhanghai.android.files.backup.backupTargetPaths
import me.zhanghai.android.files.backup.withoutNestedFolders
import me.zhanghai.android.files.compat.mainExecutorCompat
import me.zhanghai.android.files.file.AppPrivateStorage
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.asFileSize
import me.zhanghai.android.files.file.fileProviderUri
import me.zhanghai.android.files.file.isAppPrivatePath
import me.zhanghai.android.files.file.isImage
import me.zhanghai.android.files.file.isVideo
import me.zhanghai.android.files.file.loadFileItem
import me.zhanghai.android.files.filelist.OpenFileAsDialogActivity
import me.zhanghai.android.files.filelist.OpenFileAsDialogFragment
import me.zhanghai.android.files.player.isPlayableAudio
import me.zhanghai.android.files.provider.archive.archiveFile
import me.zhanghai.android.files.provider.archive.archiver.ArchiveWriter
import me.zhanghai.android.files.provider.archive.archiver.ReadArchive
import me.zhanghai.android.files.provider.archive.createArchiveRootPath
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.provider.common.ByteString
import me.zhanghai.android.files.provider.common.ByteStringBuilder
import me.zhanghai.android.files.provider.common.InvalidFileNameException
import me.zhanghai.android.files.provider.common.PosixFileModeBit
import me.zhanghai.android.files.provider.common.PosixFileType
import me.zhanghai.android.files.provider.common.PosixFileStore
import me.zhanghai.android.files.provider.common.PosixGroup
import me.zhanghai.android.files.provider.common.PosixPrincipal
import me.zhanghai.android.files.provider.common.PosixUser
import me.zhanghai.android.files.provider.common.ProgressCopyOption
import me.zhanghai.android.files.provider.common.ReadOnlyFileSystemException
import me.zhanghai.android.files.provider.common.UserActionRequiredException
import me.zhanghai.android.files.provider.common.asByteStringListPath
import me.zhanghai.android.files.provider.common.copyTo
import me.zhanghai.android.files.provider.common.createDirectories
import me.zhanghai.android.files.provider.common.createDirectory
import me.zhanghai.android.files.provider.common.createFile
import me.zhanghai.android.files.provider.common.delete
import me.zhanghai.android.files.provider.common.deleteIfExists
import me.zhanghai.android.files.provider.common.exists
import me.zhanghai.android.files.provider.common.getFileStore
import me.zhanghai.android.files.provider.common.getMode
import me.zhanghai.android.files.provider.common.getPath
import me.zhanghai.android.files.provider.common.isDirectory
import me.zhanghai.android.files.provider.common.moveTo
import me.zhanghai.android.files.provider.common.newByteChannel
import me.zhanghai.android.files.provider.common.newDirectoryStream
import me.zhanghai.android.files.provider.common.newInputStream
import me.zhanghai.android.files.provider.common.newOutputStream
import me.zhanghai.android.files.provider.common.open
import me.zhanghai.android.files.provider.common.partFileJournal
import me.zhanghai.android.files.provider.common.toJournalString
import me.zhanghai.android.files.provider.common.readAttributes
import me.zhanghai.android.files.provider.common.readSymbolicLinkByteString
import me.zhanghai.android.files.provider.common.resolveForeign
import me.zhanghai.android.files.provider.common.restoreSeLinuxContext
import me.zhanghai.android.files.provider.common.setGroup
import me.zhanghai.android.files.provider.common.setMode
import me.zhanghai.android.files.provider.common.setOwner
import me.zhanghai.android.files.provider.common.setSeLinuxContext
import me.zhanghai.android.files.provider.common.toByteString
import me.zhanghai.android.files.provider.common.toModeString
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.trash.Trash
import me.zhanghai.android.files.trash.TrashEntry
import me.zhanghai.android.files.util.asFileName
import me.zhanghai.android.files.util.createInstallPackageIntent
import me.zhanghai.android.files.util.createIntent
import me.zhanghai.android.files.util.createSendStreamIntent
import me.zhanghai.android.files.util.createViewIntent
import me.zhanghai.android.files.util.extraPath
import me.zhanghai.android.files.util.getQuantityString
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.showToast
import me.zhanghai.android.files.util.toEnumSet
import me.zhanghai.android.files.util.withChooser
import me.zhanghai.android.files.vault.Vault
import me.zhanghai.android.files.vault.VaultEntry
import me.zhanghai.android.files.vault.copyInterruptiblyTo
import me.zhanghai.android.files.viewer.audio.AudioPlayerActivity
import me.zhanghai.android.files.viewer.image.ImageViewerActivity
import me.zhanghai.android.files.viewer.pdf.PdfViewerActivity
import me.zhanghai.android.files.viewer.video.VideoPlayerActivity
import me.zhanghai.android.files.viewer.text.TextEditorInternalActivity
import me.zhanghai.android.files.viewer.text.allowExternalTextEditorTarget
import me.zhanghai.android.files.viewer.text.fileUri
import me.zhanghai.android.files.viewer.text.isTextEditorType
import me.zhanghai.android.files.viewer.text.withoutExportedTextEditor
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveException

fun FileJob.getString(@StringRes stringRes: Int): String {
    return service.getString(stringRes)
}

fun FileJob.getString(@StringRes stringRes: Int, vararg formatArguments: Any?): String {
    return service.getString(stringRes, *formatArguments)
}

fun FileJob.getQuantityString(@PluralsRes pluralRes: Int, quantity: Int): String {
    return service.getQuantityString(pluralRes, quantity)
}

fun FileJob.getQuantityString(
    @PluralsRes pluralRes: Int,
    quantity: Int,
    vararg formatArguments: Any?
): String {
    return service.getQuantityString(pluralRes, quantity, *formatArguments)
}

internal fun FileJob.postNotification(
    title: CharSequence,
    text: CharSequence?,
    subText: CharSequence?,
    info: CharSequence?,
    max: Int,
    progress: Int,
    indeterminate: Boolean,
    showCancel: Boolean
) {
    val notification = fileJobNotificationTemplate.createBuilder(service).apply {
        setContentTitle(title)
        setContentText(text)
        setSubText(subText)
        setContentInfo(info)
        setProgress(max, progress, indeterminate)
        // TODO
        //setContentIntent()
        if (showCancel) {
            val intent = FileJobReceiver.createIntent(id)
            val pendingIntent = PendingIntent.getBroadcast(
                service, id + 1, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            addAction(
                R.drawable.close_icon_white_24dp, getString(android.R.string.cancel), pendingIntent
            )
        }
    }.build()
    service.notificationManager.notify(id, notification)
}

private const val PROGRESS_INTERVAL_MILLIS = 200L

private const val NOTIFICATION_INTERVAL_MILLIS = 500L

private fun FileJob.showToast(textRes: Int, duration: Int = Toast.LENGTH_SHORT) {
    service.mainExecutorCompat.execute {
        service.showToast(textRes, duration)
    }
}

private fun FileJob.showToast(text: CharSequence, duration: Int = Toast.LENGTH_SHORT) {
    service.mainExecutorCompat.execute {
        service.showToast(text, duration)
    }
}

private fun FileJob.getFileName(path: Path): String =
    if (path.isAbsolute && path.nameCount == 0) {
        path.fileSystem.separator
    } else {
        path.fileName.toString()
    }

private fun FileJob.getTargetFileName(source: Path): Path {
    if (source.isArchivePath) {
        val archiveFile = source.archiveFile.asByteStringListPath()
        val archiveRoot = archiveFile.createArchiveRootPath()
        if (source == archiveRoot) {
            return archiveFile.fileSystem.getPath(
                archiveFile.fileNameByteString!!.asFileName().baseName
            )
        }
    }
    return source.fileName
}

// The attributes for start path prefers following links, but falls back to not following.
// FileVisitResult returned from visitor may be ignored and always considered CONTINUE.
@Throws(IOException::class)
private fun FileJob.walkFileTreeForSettingAttributes(
    start: Path,
    recursive: Boolean,
    visitor: FileVisitor<in Path>
): Path {
    val attributes = try {
        start.readAttributes(BasicFileAttributes::class.java)
    } catch (ignored: IOException) {
        try {
            start.readAttributes(BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        } catch (e: IOException) {
            visitor.visitFileFailed(start, e)
            return start
        }
    }
    if (!recursive || !attributes.isDirectory) {
        visitor.visitFile(start, attributes)
        return start
    }
    val directoryStream = try {
        start.newDirectoryStream()
    } catch (e: IOException) {
        visitor.visitFileFailed(start, e)
        return start
    }
    directoryStream.use {
        visitor.preVisitDirectory(start, attributes)
        try {
            directoryStream.forEach { Files.walkFileTree(it, visitor) }
        } catch (e: DirectoryIteratorException) {
            visitor.postVisitDirectory(start, e.cause)
            return start
        }
    }
    visitor.postVisitDirectory(start, null)
    return start
}

@Throws(InterruptedIOException::class)
private fun FileJob.throwIfInterrupted() {
    if (Thread.interrupted()) {
        throw InterruptedIOException()
    }
}

private fun Exception.isInterruptedFileJob(): Boolean =
    this is InterruptedIOException || this is ArchiveException && code == OsConstants.EINTR ||
        Thread.interrupted()

@Throws(IOException::class)
private fun FileJob.scan(sources: List<Path?>, @PluralsRes notificationTitleRes: Int): ScanInfo {
    val scanInfo = ScanInfo()
    for (source in sources) {
        Files.walkFileTree(source, object : SimpleFileVisitor<Path>() {
            @Throws(IOException::class)
            override fun preVisitDirectory(
                directory: Path,
                attributes: BasicFileAttributes
            ): FileVisitResult {
                scanPath(attributes, scanInfo, notificationTitleRes)
                throwIfInterrupted()
                return FileVisitResult.CONTINUE
            }

            @Throws(IOException::class)
            override fun visitFile(file: Path, attributes: BasicFileAttributes): FileVisitResult {
                scanPath(attributes, scanInfo, notificationTitleRes)
                throwIfInterrupted()
                return FileVisitResult.CONTINUE
            }

            @Throws(IOException::class)
            override fun visitFileFailed(file: Path, exception: IOException): FileVisitResult {
                exception.printStackTrace()
                if (exception is InterruptedIOException) {
                    throw exception
                }
                scanInfo.incrementFileCount()
                throwIfInterrupted()
                return FileVisitResult.CONTINUE
            }
        })
    }
    postScanNotification(scanInfo, notificationTitleRes)
    return scanInfo
}

@Throws(IOException::class)
private fun FileJob.scan(source: Path, @PluralsRes notificationTitleRes: Int): ScanInfo {
    return scan(listOf(source), notificationTitleRes)
}

@Throws(IOException::class)
private fun FileJob.scan(
    source: Path,
    recursive: Boolean,
    @PluralsRes notificationTitleRes: Int
): ScanInfo {
    if (recursive) {
        return scan(source, notificationTitleRes)
    }
    val scanInfo = ScanInfo()
    val attributes = source.readAttributes(
        BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS
    )
    scanPath(attributes, scanInfo, notificationTitleRes)
    throwIfInterrupted()
    return scanInfo
}

private fun FileJob.scanPath(
    attributes: BasicFileAttributes,
    scanInfo: ScanInfo,
    @PluralsRes notificationTitleRes: Int
) {
    scanInfo.incrementFileCount()
    scanInfo.addToSize(attributes.size())
    postScanNotification(scanInfo, notificationTitleRes)
}

private fun FileJob.postScanNotification(scanInfo: ScanInfo, @PluralsRes titleRes: Int) {
    if (!scanInfo.shouldPostNotification()) {
        return
    }
    val size = scanInfo.size.asFileSize().formatHumanReadable(service)
    val fileCount: Int = scanInfo.fileCount
    val title: String = getQuantityString(titleRes, fileCount, fileCount, size)
    postNotification(title, null, null, null, 0, 0, true, true)
}

private class ScanInfo {
    var fileCount = 0
        private set
    var size = 0L
        private set

    private var lastNotificationTimeMillis = 0L

    fun incrementFileCount() {
        ++fileCount
    }

    fun addToSize(size: Long) {
        this.size += size
    }

    fun shouldPostNotification(): Boolean {
        val currentTimeMillis = System.currentTimeMillis()
        return if (fileCount % 100 == 0
            || lastNotificationTimeMillis + NOTIFICATION_INTERVAL_MILLIS < currentTimeMillis) {
            lastNotificationTimeMillis = currentTimeMillis
            true
        } else {
            false
        }
    }
}

private fun FileJob.postTransferSizeNotification(
    transferInfo: TransferInfo,
    currentSource: Path,
    @StringRes titleOneRes: Int,
    @PluralsRes titleMultipleRes: Int
) {
    if (!transferInfo.shouldPostNotification()) {
        return
    }
    val title: String
    var text: String
    val fileCount = transferInfo.fileCount
    val target = transferInfo.target!!
    val size = transferInfo.size
    val transferredSize = transferInfo.transferredSize
    if (fileCount == 1) {
        title = getString(titleOneRes, getFileName(currentSource), getFileName(target))
        val sizeString = size.asFileSize().formatHumanReadable(service)
        val transferredSizeString = transferredSize.asFileSize().formatHumanReadable(service)
        text = getString(
            R.string.file_job_transfer_size_notification_text_one_format, transferredSizeString,
            sizeString
        )
    } else {
        title = getQuantityString(titleMultipleRes, fileCount, fileCount, getFileName(target))
        val currentFileIndex = (transferInfo.transferredFileCount + 1)
            .coerceAtMost(fileCount)
        text = getString(
            R.string.file_job_transfer_size_notification_text_multiple_format, currentFileIndex,
            fileCount
        )
    }
    val estimate = estimateTransfer(
        transferredSize, size, System.currentTimeMillis() - transferInfo.startTimeMillis
    )
    if (estimate != null) {
        text = getString(
            R.string.file_job_transfer_speed_format, text,
            estimate.bytesPerSecond.asFileSize().formatHumanReadable(service),
            DateUtils.formatElapsedTime(estimate.remainingSeconds)
        )
    }
    val max: Int
    val progress: Int
    if (size <= Int.MAX_VALUE) {
        max = size.toInt()
        progress = transferredSize.toInt()
    } else {
        var maxLong = size
        var progressLong = transferredSize
        while (maxLong > Int.MAX_VALUE) {
            maxLong /= 2
            progressLong /= 2
        }
        max = maxLong.toInt()
        progress = progressLong.toInt()
    }
    postNotification(title, text, null, null, max, progress, false, true)
}

private fun FileJob.postTransferCountNotification(
    transferInfo: TransferInfo,
    currentPath: Path,
    @StringRes titleOneRes: Int,
    @PluralsRes titleMultipleRes: Int
) {
    if (!transferInfo.shouldPostNotification()) {
        return
    }
    val title: String
    val text: String?
    val max: Int
    val progress: Int
    val indeterminate: Boolean
    val fileCount = transferInfo.fileCount
    if (fileCount == 1) {
        title = getString(titleOneRes, getFileName(currentPath))
        text = null
        max = 0
        progress = 0
        indeterminate = true
    } else {
        title = getQuantityString(titleMultipleRes, fileCount, fileCount)
        val transferredFileCount = transferInfo.transferredFileCount
        val currentFileIndex = (transferredFileCount + 1).coerceAtMost(fileCount)
        text = getString(
            R.string.file_job_transfer_count_notification_text_multiple_format, currentFileIndex,
            fileCount
        )
        max = fileCount
        progress = transferredFileCount
        indeterminate = false
    }
    postNotification(title, text, null, null, max, progress, indeterminate, true)
}

private class TransferInfo(scanInfo: ScanInfo, val target: Path?) {
    var fileCount: Int = scanInfo.fileCount
        private set
    var transferredFileCount = 0
        private set
    var size: Long = scanInfo.size
        private set
    var transferredSize = 0L
        private set

    private var lastNotificationTimeMillis = 0L

    val startTimeMillis = System.currentTimeMillis()

    fun incrementTransferredFileCount() {
        ++transferredFileCount
    }

    fun addTransferredFile(path: Path) {
        ++transferredFileCount
        try {
            transferredSize += path.readAttributes(
                BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS
            ).size()
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    fun skipFile(path: Path) {
        --fileCount
        try {
            size -= path.readAttributes(
                BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS
            ).size()
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    fun skipFileIgnoringSize() {
        --fileCount
    }

    fun addToTransferredSize(size: Long) {
        transferredSize += size
    }

    fun shouldPostNotification(): Boolean {
        val currentTimeMillis = System.currentTimeMillis()
        return if (lastNotificationTimeMillis + NOTIFICATION_INTERVAL_MILLIS < currentTimeMillis) {
            lastNotificationTimeMillis = currentTimeMillis
            true
        } else {
            false
        }
    }
}

// TODO: Make invalid file name, remount etc user actions as well.
@Throws(InterruptedIOException::class)
private fun FileJob.showUserAction(exception: UserActionRequiredException): Boolean =
    try {
        runBlocking {
            suspendCoroutine { continuation ->
                val userAction = exception.getUserAction(continuation, service)
                BackgroundActivityStarter.startActivity(
                    userAction.intent, userAction.title, userAction.message, service
                )
            }
        }
    } catch (e: InterruptedException) {
        throw InterruptedIOException().apply { initCause(e) }
    }

@Throws(InterruptedIOException::class)
private fun FileJob.showErrorDialog(
    title: CharSequence,
    message: CharSequence,
    readOnlyFileStore: PosixFileStore?,
    showAll: Boolean,
    positiveButtonText: CharSequence?,
    negativeButtonText: CharSequence?,
    neutralButtonText: CharSequence?
): ErrorResult =
    prompts?.error(title, message, positiveButtonText, negativeButtonText, neutralButtonText) ?: try {
        runBlocking {
            suspendCoroutine { continuation ->
                BackgroundActivityStarter.startActivity(
                    FileJobErrorDialogActivity::class.createIntent().putArgs(
                        FileJobErrorDialogFragment.Args(
                            title, message, readOnlyFileStore, showAll, positiveButtonText,
                            negativeButtonText, neutralButtonText
                        ) { action, isAll ->
                            continuation.resume(ErrorResult(action, isAll))
                        }
                    ), title, message, service
                )
            }
        }
    } catch (e: InterruptedException) {
        throw InterruptedIOException().apply { initCause(e) }
    }

private fun FileJob.getReadOnlyFileStore(path: Path, exception: IOException): PosixFileStore? {
    if (exception !is ReadOnlyFileSystemException || !path.isLinuxPath) {
        return null
    }
    val fileStore = try {
        path.getFileStore() as PosixFileStore
    } catch (e: IOException) {
        e.printStackTrace()
        return null
    }
    return if (fileStore.isReadOnly) fileStore else null
}

internal class ErrorResult(
    val action: FileJobErrorAction,
    val isAll: Boolean
)

/** Answers a job's error and conflict questions in place of the dialogs; only tests set one (see [FileJob.prompts]). */
internal interface FileJobPrompts {
    fun error(
        title: CharSequence,
        message: CharSequence,
        positiveButtonText: CharSequence?,
        negativeButtonText: CharSequence?,
        neutralButtonText: CharSequence?
    ): ErrorResult

    fun conflict(sourceFile: FileItem, targetFile: FileItem, type: CopyMoveType): ConflictResult
}

@Throws(IOException::class)
private fun FileJob.showConflictDialog(
    sourceFile: FileItem,
    targetFile: FileItem,
    type: CopyMoveType
): ConflictResult =
    prompts?.conflict(sourceFile, targetFile, type) ?: try {
        runBlocking {
            suspendCoroutine { continuation ->
                BackgroundActivityStarter.startActivity(
                    FileJobConflictDialogActivity::class.createIntent().putArgs(
                        FileJobConflictDialogFragment.Args(
                            sourceFile, targetFile, type
                        ) { action, name, all ->
                            continuation.resume(ConflictResult(action, name, all))
                        }
                    ), FileJobConflictDialogFragment.getTitle(sourceFile, targetFile, service),
                    FileJobConflictDialogFragment.getMessage(sourceFile, targetFile, type, service),
                    service
                )
            }
        }
    } catch (e: InterruptedException) {
        throw InterruptedIOException().apply { initCause(e) }
    }

/**
 * A file or folder that cannot be read while walking a tree: asks to retry, skip or cancel instead
 * of ending the whole job. [type] is null for deleting.
 */
@Throws(IOException::class)
private fun FileJob.handleVisitFailed(
    file: Path,
    exception: IOException,
    visitor: FileVisitor<Path>,
    transferInfo: TransferInfo,
    actionAllInfo: ActionAllInfo,
    type: CopyMoveType?
): FileVisitResult {
    if (exception is InterruptedIOException) {
        throw exception
    }
    exception.printStackTrace()
    // E.g. a header-encrypted archive: ask for the password, then walk the entry again.
    if (exception is UserActionRequiredException && showUserAction(exception)) {
        Files.walkFileTree(file, visitor)
        return FileVisitResult.CONTINUE
    }
    val skipAll = if (type == null) actionAllInfo.skipDeleteError else actionAllInfo.skipCopyMoveError
    if (skipAll) {
        transferInfo.skipFileIgnoringSize()
        return FileVisitResult.CONTINUE
    }
    val title = if (type == null) {
        getString(R.string.file_job_delete_error_title)
    } else {
        getString(
            type.getResourceId(
                R.string.file_job_copy_error_title_format,
                R.string.file_job_extract_error_title_format,
                R.string.file_job_move_error_title_format
            ), getFileName(file)
        )
    }
    val result = showErrorDialog(
        title,
        getString(R.string.file_job_read_error_message_format, getFileName(file), exception.toString()),
        null,
        true,
        getString(R.string.retry),
        getString(R.string.skip),
        getString(android.R.string.cancel)
    )
    return when (result.action) {
        FileJobErrorAction.POSITIVE -> {
            // Walking the entry again either succeeds or lands here again.
            Files.walkFileTree(file, visitor)
            FileVisitResult.CONTINUE
        }
        FileJobErrorAction.NEGATIVE -> {
            if (result.isAll) {
                if (type == null) {
                    actionAllInfo.skipDeleteError = true
                } else {
                    actionAllInfo.skipCopyMoveError = true
                }
            }
            transferInfo.skipFileIgnoringSize()
            FileVisitResult.CONTINUE
        }
        FileJobErrorAction.CANCELED -> {
            transferInfo.skipFileIgnoringSize()
            FileVisitResult.CONTINUE
        }
        FileJobErrorAction.NEUTRAL -> throw InterruptedIOException()
    }
}

enum class CopyMoveType {
    COPY,
    EXTRACT,
    MOVE
}

fun CopyMoveType.getResourceId(
    @AnyRes copyRes: Int,
    @AnyRes extractRes: Int,
    @AnyRes moveRes: Int
): Int =
    when (this) {
        CopyMoveType.COPY -> copyRes
        CopyMoveType.EXTRACT -> extractRes
        CopyMoveType.MOVE -> moveRes
    }

internal class ConflictResult(
    val action: FileJobConflictAction,
    val name: String?,
    val isAll: Boolean
)

private class ActionAllInfo(
    var skipCopyMoveIntoItself: Boolean = false,
    var skipCopyMoveOverItself: Boolean = false,
    var merge: Boolean = false,
    var replace: Boolean = false,
    var skipMerge: Boolean = false,
    var skipReplace: Boolean = false,
    var skipTypeMismatch: Boolean = false,
    var skipCopyMoveError: Boolean = false,
    var skipDeleteError: Boolean = false,
    var skipRestoreSeLinuxContextError: Boolean = false,
    var skipSetGroupError: Boolean = false,
    var skipSetOwnerError: Boolean = false,
    var skipSetModeError: Boolean = false,
    var skipSetSeLinuxContextError: Boolean = false
)

class ArchiveFileJob(
    private val sources: List<Path>,
    private val archiveFile: Path,
    private val format: Int,
    private val filter: Int,
    private val password: String?
) : FileJob() {
    @Throws(IOException::class)
    override fun run() {
        val scanInfo = scan(sources, R.plurals.file_job_archive_scan_notification_title_format)
        val channel = archiveFile.newByteChannel(
            StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE
        )
        var successful = false
        try {
            channel.use {
                ArchiveWriter(channel, format, filter, password).use { writer ->
                    val transferInfo = TransferInfo(scanInfo, archiveFile)
                    for (source in sources) {
                        val target = getTargetFileName(source)
                        archiveRecursively(source, writer, target, transferInfo)
                        throwIfInterrupted()
                    }
                }
            }
            successful = true
        } finally {
            if (!successful) {
                try {
                    archiveFile.deleteIfExists()
                } catch (e: IOException) {
                    e.printStackTrace()
                } catch (e: UnsupportedOperationException) {
                    e.printStackTrace()
                }
            }
        }
    }

    @Throws(IOException::class)
    private fun archiveRecursively(
        source: Path,
        writer: ArchiveWriter,
        target: Path,
        transferInfo: TransferInfo
    ) {
        Files.walkFileTree(source, object : SimpleFileVisitor<Path>() {
            @Throws(IOException::class)
            override fun preVisitDirectory(
                directory: Path,
                attributes: BasicFileAttributes
            ): FileVisitResult {
                val directoryInTarget = target.resolveForeign(source.relativize(directory))
                archive(directory, writer, directoryInTarget, archiveFile, transferInfo)
                throwIfInterrupted()
                return FileVisitResult.CONTINUE
            }

            @Throws(IOException::class)
            override fun visitFile(file: Path, attributes: BasicFileAttributes): FileVisitResult {
                val fileInTarget = target.resolveForeign(source.relativize(file))
                archive(file, writer, fileInTarget, archiveFile, transferInfo)
                throwIfInterrupted()
                return FileVisitResult.CONTINUE
            }

            @Throws(IOException::class)
            override fun visitFileFailed(file: Path, exception: IOException): FileVisitResult {
                // TODO: Prompt retry, skip, skip-all or abort.
                return super.visitFileFailed(file, exception)
            }
        })
    }
}

@Throws(IOException::class)
private fun FileJob.archive(
    file: Path,
    writer: ArchiveWriter,
    entryName: Path,
    archiveFile: Path,
    transferInfo: TransferInfo
) {
    try {
        postArchiveNotification(transferInfo, file)
        writer.write(file, entryName, PROGRESS_INTERVAL_MILLIS) {
            transferInfo.addToTransferredSize(it)
            postArchiveNotification(transferInfo, file)
        }
        transferInfo.incrementTransferredFileCount()
        postArchiveNotification(transferInfo, file)
    } catch (e: InterruptedIOException) {
        throw e
    } catch (e: IOException) {
        e.printStackTrace()
        val result = showErrorDialog(
            getString(R.string.file_job_archive_error_title_format, getFileName(file)),
            getString(
                R.string.file_job_archive_error_message_format, getFileName(archiveFile),
                e.toString()
            ),
            getReadOnlyFileStore(archiveFile, e),
            false,
            null,
            getString(android.R.string.cancel),
            null
        )
        when (result.action) {
            FileJobErrorAction.NEGATIVE, FileJobErrorAction.CANCELED ->
                throw InterruptedIOException()
            else -> throw AssertionError(result.action)
        }
    }
}

private fun FileJob.postArchiveNotification(transferInfo: TransferInfo, currentFile: Path) {
    postTransferSizeNotification(
        transferInfo, currentFile, R.string.file_job_archive_notification_title_one_format,
        R.plurals.file_job_archive_notification_title_multiple_format
    )
}

class CopyFileJob(private val sources: List<Path>, private val targetDirectory: Path) : FileJob() {
    @Throws(IOException::class)
    override fun run() {
        val isExtract = sources.all { it.isArchivePath }
        val scanInfo = scan(
            sources, if (isExtract) {
                R.plurals.file_job_extract_scan_notification_title_format
            } else {
                R.plurals.file_job_copy_scan_notification_title_format
            }
        )
        val transferInfo = TransferInfo(scanInfo, targetDirectory)
        val actionAllInfo = ActionAllInfo()
        for (source in sources) {
            val target = if (source.parent == targetDirectory) {
                getTargetPathForDuplicate(source)
            } else {
                targetDirectory.resolveForeign(getTargetFileName(source))
            }
            copyRecursively(source, target, isExtract, transferInfo, actionAllInfo)
            throwIfInterrupted()
        }
    }

    @Throws(IOException::class)
    private fun copyRecursively(
        source: Path,
        target: Path,
        isExtract: Boolean,
        transferInfo: TransferInfo,
        actionAllInfo: ActionAllInfo
    ) {
        val directoryTargets = DirectoryTargets(source, target)
        Files.walkFileTree(source, object : SimpleFileVisitor<Path>() {
            @Throws(IOException::class)
            override fun preVisitDirectory(
                directory: Path,
                attributes: BasicFileAttributes
            ): FileVisitResult {
                val directoryInTarget = directoryTargets.of(directory)
                if (isExtract && directoryInTarget.escapes(directoryTargets.root)) {
                    return FileVisitResult.SKIP_SUBTREE
                }
                var finalTarget = directoryInTarget
                val copied = copy(
                    directory, directoryInTarget, isExtract, transferInfo, actionAllInfo
                ) { finalTarget = it }
                directoryTargets[directory] = finalTarget
                throwIfInterrupted()
                return if (copied) FileVisitResult.CONTINUE else FileVisitResult.SKIP_SUBTREE
            }

            @Throws(IOException::class)
            override fun visitFile(file: Path, attributes: BasicFileAttributes): FileVisitResult {
                val fileInTarget = directoryTargets.of(file)
                if (isExtract && fileInTarget.escapes(directoryTargets.root)) {
                    return FileVisitResult.CONTINUE
                }
                // On network targets a link's effect cannot be checked, so links from archives are not created.
                if (isExtract && attributes.isSymbolicLink && !target.isLinuxPath) {
                    return FileVisitResult.CONTINUE
                }
                copy(file, fileInTarget, isExtract, transferInfo, actionAllInfo)
                throwIfInterrupted()
                return FileVisitResult.CONTINUE
            }

            @Throws(IOException::class)
            override fun visitFileFailed(file: Path, exception: IOException): FileVisitResult =
                handleVisitFailed(
                    file, exception, this, transferInfo, actionAllInfo, if (isExtract) {
                        CopyMoveType.EXTRACT
                    } else {
                        CopyMoveType.COPY
                    }
                )
        })
    }

    /**
     * Extracting must stay inside [root]: neither ".." nor a symlink unpacked from the same archive may
     * send a later entry somewhere else ("zip slip"). Such entries are skipped.
     */
    internal fun Path.escapes(root: Path): Boolean {
        if (this == root) {
            return false
        }
        if (!normalize().startsWith(root.normalize())) {
            return true
        }
        if (!isLinuxPath || !root.isLinuxPath) {
            // "/" is not the only separator here: an SMB share (or a Windows server) reads "\" as one and
            // "C:" as a drive, so an entry like "..\..\evil" would leave the target there.
            val normalized = normalize()
            return (root.normalize().nameCount until normalized.nameCount).any {
                val name = normalized.getName(it).toString()
                '\\' in name || (name.length >= 2 && name[1] == ':' && name[0].isLetter())
            }
        }
        val rootFile = java.io.File(root.toString())
        val rootReal = if (rootFile.exists()) {
            rootFile.canonicalPath
        } else {
            java.io.File(rootFile.parentFile!!.canonicalPath, rootFile.name).path
        }
        val parentReal = java.io.File(parent.toString()).canonicalPath
        return parentReal != rootReal && !parentReal.startsWith("$rootReal/")
    }

    internal fun getTargetPathForDuplicate(source: Path): Path {
        source.asByteStringListPath()
        val sourceFileName = source.fileNameByteString!!
        // We do want to follow symbolic links here.
        val countEndIndex = if (source.isDirectory()) {
            sourceFileName.length
        } else {
            // A dot file like ".bashrc" has an empty base name: it is numbered whole, so it stays hidden.
            sourceFileName.asFileName().baseName.length.takeIf { it > 0 } ?: sourceFileName.length
        }
        val countInfo = getDuplicateCountInfo(sourceFileName, countEndIndex)
        var i = countInfo.count + 1
        while (i > 0) {
            val targetFileName = setDuplicateCount(sourceFileName, countInfo, i)
            val target = source.resolveSibling(targetFileName)
            if (!target.exists(LinkOption.NOFOLLOW_LINKS)) {
                return target
            }
            ++i
        }
        // Just leave it to conflict handling logic.
        return source
    }

    private fun getDuplicateCountInfo(fileName: ByteString, countEnd: Int): DuplicateCountInfo {
        while (true) {
            // /(?<=.) \(\d+\)$/
            var index = countEnd - 1
            // \)
            if (index < 0 || fileName[index] != ')'.code.toByte()) {
                break
            }
            --index
            // \d+
            val digitsEndInclusive = index
            while (index >= 0) {
                val b = fileName[index]
                if (b < '0'.code.toByte() || b > '9'.code.toByte()) {
                    break
                }
                --index
            }
            if (index == digitsEndInclusive) {
                break
            }
            val countString = fileName.substring(index + 1, digitsEndInclusive + 1).toString()
            val count = try {
                countString.toInt()
            } catch (e: NumberFormatException) {
                break
            }
            // \(
            if (index < 0 || fileName[index] != '('.code.toByte()) {
                break
            }
            --index
            //
            if (index < 0 || fileName[index] != ' '.code.toByte()) {
                break
            }
            // (?<=.)
            if (index == 0) {
                break
            }
            return DuplicateCountInfo(index, countEnd, count)
        }
        return DuplicateCountInfo(countEnd, countEnd, 0)
    }

    private fun setDuplicateCount(
        fileName: ByteString,
        countInfo: DuplicateCountInfo,
        count: Int
    ): ByteString {
        return ByteStringBuilder(fileName.substring(0, countInfo.countStart))
            .append(" ($count)".toByteString())
            .append(fileName.substring(countInfo.countEnd))
            .toByteString()
    }

    private class DuplicateCountInfo(val countStart: Int, val countEnd: Int, val count: Int)
}

@Throws(IOException::class)
private fun FileJob.copy(
    source: Path,
    target: Path,
    isExtract: Boolean,
    transferInfo: TransferInfo,
    actionAllInfo: ActionAllInfo,
    onRenamed: (Path) -> Unit = {}
): Boolean =
    copyOrMove(
        source, target, if (isExtract) CopyMoveType.EXTRACT else CopyMoveType.COPY, true, false,
        transferInfo, actionAllInfo, onRenamed
    )

class CreateFileJob(private val path: Path, private val createDirectory: Boolean) : FileJob() {
    @Throws(IOException::class)
    override fun run() {
        create(path, createDirectory)
    }
}

@Throws(IOException::class)
private fun FileJob.create(path: Path, createDirectory: Boolean) {
    var retry: Boolean
    do {
        retry = false
        try {
            if (createDirectory) {
                path.createDirectory()
            } else {
                path.createFile()
            }
        } catch (e: InterruptedIOException) {
            throw e
        } catch (e: IOException) {
            e.printStackTrace()
            if (e is UserActionRequiredException) {
                val result = showUserAction(e)
                if (result) {
                    retry = true
                    continue
                }
            }
            val result = showErrorDialog(
                getString(R.string.file_job_create_error_title),
                getString(
                    R.string.file_job_create_error_message_format, getFileName(path), e.toString()
                ),
                getReadOnlyFileStore(path, e),
                false,
                getString(R.string.retry),
                getString(android.R.string.cancel),
                null
            )
            when (result.action) {
                FileJobErrorAction.POSITIVE -> {
                    retry = true
                    continue
                }
                FileJobErrorAction.NEGATIVE, FileJobErrorAction.CANCELED ->
                    throw InterruptedIOException()
                else -> throw AssertionError(result.action)
            }
        }
    } while (retry)
}

class DeleteFileJob(
    private val paths: List<Path>,
    private val permanently: Boolean = false
) : FileJob() {
    @Throws(IOException::class)
    override fun run() {
        val (trashPaths, permanentPaths) = if (!permanently && Trash.isEnabled) {
            paths.partition { Trash.canTrash(it) }
        } else {
            emptyList<Path>() to paths
        }
        val actionAllInfo = ActionAllInfo()
        val deletePaths = permanentPaths.toMutableList()
        for (path in trashPaths) {
            if (!moveToTrash(path, actionAllInfo)) {
                deletePaths.add(path)
            }
            throwIfInterrupted()
        }
        if (deletePaths.isEmpty()) {
            return
        }
        val scanInfo = scan(deletePaths, R.plurals.file_job_delete_scan_notification_title_format)
        val transferInfo = TransferInfo(scanInfo, null)
        for (path in deletePaths) {
            deleteRecursively(path, transferInfo, actionAllInfo)
            throwIfInterrupted()
        }
    }

    /**
     * False when the move failed and the user chose "Delete permanently" instead. That way out is offered whatever
     * the setting says: it may hide the choice up front, but a file that can't reach the trash (full volume) must
     * stay deletable. It is the neutral button, never the prominent one, and only ever for this one file: "Skip"
     * is the positive button and the only one "for all" applies to; Back skips too.
     */
    @Throws(IOException::class)
    private fun moveToTrash(path: Path, actionAllInfo: ActionAllInfo): Boolean {
        try {
            Trash.moveToTrash(path)
            return true
        } catch (e: InterruptedIOException) {
            throw e
        } catch (e: IOException) {
            e.printStackTrace()
            if (actionAllInfo.skipDeleteError) {
                return true
            }
            val result = showErrorDialog(
                getString(R.string.file_job_trash_error_title),
                getString(
                    R.string.file_job_delete_error_message_format, getFileName(path),
                    e.toString()
                ),
                getReadOnlyFileStore(path, e),
                true,
                getString(R.string.skip),
                getString(android.R.string.cancel),
                getString(R.string.trash_delete_permanently_action)
            )
            return when (result.action) {
                FileJobErrorAction.POSITIVE -> {
                    if (result.isAll) {
                        actionAllInfo.skipDeleteError = true
                    }
                    true
                }
                FileJobErrorAction.NEGATIVE -> throw InterruptedIOException()
                FileJobErrorAction.NEUTRAL -> false
                FileJobErrorAction.CANCELED -> true
            }
        }
    }

    @Throws(IOException::class)
    private fun deleteRecursively(
        path: Path,
        transferInfo: TransferInfo,
        actionAllInfo: ActionAllInfo
    ) {
        Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
            @Throws(IOException::class)
            override fun visitFile(file: Path, attributes: BasicFileAttributes): FileVisitResult {
                delete(file, transferInfo, actionAllInfo)
                throwIfInterrupted()
                return FileVisitResult.CONTINUE
            }

            @Throws(IOException::class)
            override fun visitFileFailed(file: Path, exception: IOException): FileVisitResult =
                handleVisitFailed(
                    file, exception, this, transferInfo, actionAllInfo, null
                )

            @Throws(IOException::class)
            override fun postVisitDirectory(
                directory: Path,
                exception: IOException?
            ): FileVisitResult {
                // TODO: Prompt retry, skip, skip-all or abort.
                if (exception != null) {
                    throw exception
                }
                delete(directory, transferInfo, actionAllInfo)
                throwIfInterrupted()
                return FileVisitResult.CONTINUE
            }
        })
    }
}

@Throws(IOException::class)
private fun FileJob.delete(
    path: Path, transferInfo: TransferInfo?, actionAllInfo: ActionAllInfo, movedTo: Path? = null,
    targetCreated: Boolean = false
) {
    var retry: Boolean
    do {
        retry = false
        try {
            FolderColors.duringFileOperation {
                path.delete()
                if (movedTo != null) FolderColors.finishDirectoryMove(path, movedTo, targetCreated)
                else FolderColors.delete(path)
            }
            if (transferInfo != null) {
                transferInfo.incrementTransferredFileCount()
                postDeleteNotification(transferInfo, path)
            }
        } catch (e: InterruptedIOException) {
            throw e
        } catch (e: IOException) {
            e.printStackTrace()
            if (actionAllInfo.skipDeleteError) {
                if (transferInfo != null) {
                    transferInfo.skipFileIgnoringSize()
                    postDeleteNotification(transferInfo, path)
                }
                return
            }
            if (e is UserActionRequiredException) {
                val result = showUserAction(e)
                if (result) {
                    retry = true
                    continue
                }
            }
            val result = showErrorDialog(
                getString(R.string.file_job_delete_error_title),
                getString(
                    R.string.file_job_delete_error_message_format, getFileName(path), e.toString()
                ),
                getReadOnlyFileStore(path, e),
                true,
                getString(R.string.retry),
                getString(R.string.skip),
                getString(android.R.string.cancel)
            )
            when (result.action) {
                FileJobErrorAction.POSITIVE -> {
                    retry = true
                    continue
                }
                FileJobErrorAction.NEGATIVE -> {
                    if (result.isAll) {
                        actionAllInfo.skipDeleteError = true
                    }
                    if (transferInfo != null) {
                        transferInfo.skipFileIgnoringSize()
                        postDeleteNotification(transferInfo, path)
                    }
                    return
                }
                FileJobErrorAction.CANCELED -> {
                    if (transferInfo != null) {
                        transferInfo.skipFileIgnoringSize()
                        postDeleteNotification(transferInfo, path)
                    }
                    return
                }
                FileJobErrorAction.NEUTRAL -> throw InterruptedIOException()
                else -> throw AssertionError(result.action)
            }
        }
    } while (retry)
}

private fun FileJob.postDeleteNotification(transferInfo: TransferInfo, currentPath: Path) {
    postTransferCountNotification(
        transferInfo, currentPath, R.string.file_job_delete_notification_title_one_format,
        R.plurals.file_job_delete_notification_title_multiple_format
    )
}

class MoveFileJob(private val sources: List<Path>, private val targetDirectory: Path) : FileJob() {
    @Throws(IOException::class)
    override fun run() {
        val sourcesToMove = mutableListOf<Path>()
        for (source in sources) {
            val target = targetDirectory.resolveForeign(source.fileName)
            try {
                moveAtomically(source, target)
            } catch (e: InterruptedIOException) {
                throw e
            } catch (e: IOException) {
                sourcesToMove.add(source)
            }
            throwIfInterrupted()
        }
        val scanInfo = scan(sourcesToMove, R.plurals.file_job_move_scan_notification_title_format)
        val transferInfo = TransferInfo(scanInfo, targetDirectory)
        val actionAllInfo = ActionAllInfo()
        for (source in sourcesToMove) {
            val target = targetDirectory.resolveForeign(source.fileName)
            moveRecursively(source, target, transferInfo, actionAllInfo)
            throwIfInterrupted()
        }
    }

    @Throws(IOException::class)
    private fun moveRecursively(
        source: Path,
        target: Path,
        transferInfo: TransferInfo,
        actionAllInfo: ActionAllInfo
    ) {
        val createdDirectories = mutableSetOf<String>()
        val retainedDirectories = mutableSetOf<String>()
        val directoryTargets = DirectoryTargets(source, target)
        Files.walkFileTree(source, object : SimpleFileVisitor<Path>() {
            @Throws(IOException::class)
            override fun preVisitDirectory(
                directory: Path,
                attributes: BasicFileAttributes
            ): FileVisitResult {
                val directoryInTarget = directoryTargets.of(directory)
                try {
                    moveAtomically(directory, directoryInTarget)
                    throwIfInterrupted()
                    return FileVisitResult.SKIP_SUBTREE
                } catch (e: InterruptedIOException) {
                    throw e
                } catch (e: IOException) {
                    e.printStackTrace()
                }
                // False when the target directory already existed: the walk then merges and must not take its colour.
                val creating = !directoryInTarget.exists(LinkOption.NOFOLLOW_LINKS)
                var finalTarget = directoryInTarget
                val copied = copyForMove(directory, directoryInTarget, transferInfo, actionAllInfo) {
                    finalTarget = it
                }
                directoryTargets[directory] = finalTarget
                if (copied && creating) createdDirectories += directory.toString()
                if (!copied) retainDirectoryAndParents(directory, source, retainedDirectories)
                throwIfInterrupted()
                return if (copied) FileVisitResult.CONTINUE else FileVisitResult.SKIP_SUBTREE
            }

            @Throws(IOException::class)
            override fun visitFile(file: Path, attributes: BasicFileAttributes): FileVisitResult {
                val fileInTarget = directoryTargets.of(file)
                try {
                    moveAtomically(file, fileInTarget)
                    throwIfInterrupted()
                    return FileVisitResult.CONTINUE
                } catch (e: InterruptedIOException) {
                    throw e
                } catch (e: IOException) {
                    e.printStackTrace()
                }
                val moved = moveByCopy(file, fileInTarget, transferInfo, actionAllInfo)
                if (!moved) retainDirectoryAndParents(file.parent, source, retainedDirectories)
                throwIfInterrupted()
                return FileVisitResult.CONTINUE
            }

            @Throws(IOException::class)
            override fun visitFileFailed(file: Path, exception: IOException): FileVisitResult =
                handleVisitFailed(
                    file, exception, this, transferInfo, actionAllInfo, CopyMoveType.MOVE
                )

            @Throws(IOException::class)
            override fun postVisitDirectory(
                directory: Path,
                exception: IOException?
            ): FileVisitResult? {
                if (exception != null) {
                    throw exception
                }
                if (shouldDeleteMovedDirectory(directory, retainedDirectories)) {
                    val directoryInTarget = directoryTargets.of(directory)
                    delete(
                        directory, null, actionAllInfo, directoryInTarget,
                        targetCreated = directory.toString() in createdDirectories
                    )
                }
                throwIfInterrupted()
                return FileVisitResult.CONTINUE
            }
        })
    }
}

/** Where each folder of a walk went, so a folder renamed in the conflict dialog takes its content along. */
private class DirectoryTargets(private val source: Path, private val target: Path) {
    private val targets = mutableMapOf<Path, Path>()

    val root: Path
        get() = targets[source] ?: target

    operator fun set(directory: Path, directoryInTarget: Path) {
        targets[directory] = directoryInTarget
    }

    fun of(path: Path): Path =
        targets[path] ?: targets[path.parent]?.resolveForeign(path.fileName)
            ?: target.resolveForeign(source.relativize(path))
}

internal fun shouldDeleteMovedDirectory(directory: Path, retainedDirectories: Set<String>): Boolean =
    directory.toString() !in retainedDirectories

internal fun retainDirectoryAndParents(
    directory: Path,
    root: Path,
    retainedDirectories: MutableSet<String>
) {
    var current = directory
    while (true) {
        retainedDirectories += current.toString()
        if (current == root) return
        current = current.parent ?: return
    }
}

@Throws(IOException::class)
private fun FileJob.copyForMove(
    source: Path,
    target: Path,
    transferInfo: TransferInfo,
    actionAllInfo: ActionAllInfo,
    onRenamed: (Path) -> Unit = {}
): Boolean = copyOrMove(source, target, CopyMoveType.MOVE, true, true, transferInfo, actionAllInfo, onRenamed)

@Throws(IOException::class)
private fun FileJob.moveAtomically(source: Path, target: Path) {
    FolderColors.duringFileOperation {
        source.moveTo(target, LinkOption.NOFOLLOW_LINKS, StandardCopyOption.ATOMIC_MOVE)
        FolderColors.move(source, target)
    }
}

@Throws(IOException::class)
private fun FileJob.moveByCopy(
    source: Path,
    target: Path,
    transferInfo: TransferInfo,
    actionAllInfo: ActionAllInfo
): Boolean =
    copyOrMove(source, target, CopyMoveType.MOVE, false, true, transferInfo, actionAllInfo)

// @see https://github.com/GNOME/nautilus/blob/master/src/nautilus-file-operations.c copy_move_file
@Throws(IOException::class)
private fun FileJob.copyOrMove(
    source: Path,
    target: Path,
    type: CopyMoveType,
    useCopy: Boolean,
    copyAttributes: Boolean,
    transferInfo: TransferInfo,
    actionAllInfo: ActionAllInfo,
    onRenamed: (Path) -> Unit = {}
): Boolean {
    val targetParent = target.parent
    if (targetParent.startsWith(source)) {
        // Don't allow copy/move into the source itself.
        if (actionAllInfo.skipCopyMoveIntoItself) {
            transferInfo.skipFile(source)
            postCopyMoveNotification(transferInfo, source, type)
            return false
        }
        val result = showErrorDialog(
            getString(
                type.getResourceId(
                    R.string.file_job_cannot_copy_into_itself_title,
                    R.string.file_job_cannot_extract_into_itself_title,
                    R.string.file_job_cannot_move_into_itself_title
                )
            ),
            getString(R.string.file_job_cannot_copy_move_into_itself_message),
            null,
            true,
            getString(R.string.skip),
            getString(android.R.string.cancel),
            null
        )
        return when (result.action) {
            FileJobErrorAction.POSITIVE -> {
                if (result.isAll) {
                    actionAllInfo.skipCopyMoveIntoItself = true
                }
                transferInfo.skipFile(source)
                postCopyMoveNotification(transferInfo, source, type)
                false
            }
            FileJobErrorAction.CANCELED -> {
                transferInfo.skipFile(source)
                postCopyMoveNotification(transferInfo, source, type)
                false
            }
            FileJobErrorAction.NEGATIVE -> throw InterruptedIOException()
            else -> throw AssertionError(result.action)
        }
    }
    if (source.startsWith(target)) {
        // Don't allow copy/move over the source itself or its ancestors.
        if (actionAllInfo.skipCopyMoveOverItself) {
            transferInfo.skipFile(source)
            postCopyMoveNotification(transferInfo, source, type)
            return false
        }
        val result = showErrorDialog(
            getString(
                type.getResourceId(
                    R.string.file_job_cannot_copy_over_itself_title,
                    R.string.file_job_cannot_extract_over_itself_title,
                    R.string.file_job_cannot_move_over_itself_title
                )
            ),
            getString(R.string.file_job_cannot_copy_move_over_itself_message),
            null,
            true,
            getString(R.string.skip),
            getString(android.R.string.cancel),
            null
        )
        return when (result.action) {
            FileJobErrorAction.POSITIVE -> {
                if (result.isAll) {
                    actionAllInfo.skipCopyMoveOverItself = true
                }
                transferInfo.skipFile(source)
                postCopyMoveNotification(transferInfo, source, type)
                false
            }
            FileJobErrorAction.CANCELED -> {
                transferInfo.skipFile(source)
                postCopyMoveNotification(transferInfo, source, type)
                false
            }
            FileJobErrorAction.NEGATIVE -> throw InterruptedIOException()
            else -> throw AssertionError(result.action)
        }
    }
    var target = target
    var replaceExisting = false
    var retry: Boolean
    do {
        retry = false
        val options = mutableListOf<CopyOption>().apply {
            this += LinkOption.NOFOLLOW_LINKS
            if (copyAttributes) {
                this += StandardCopyOption.COPY_ATTRIBUTES
            }
            if (replaceExisting) {
                this += StandardCopyOption.REPLACE_EXISTING
            }
            this += ProgressCopyOption(PROGRESS_INTERVAL_MILLIS) {
                transferInfo.addToTransferredSize(it)
                postCopyMoveNotification(transferInfo, source, type)
            }
        }.toTypedArray()
        try {
            postCopyMoveNotification(transferInfo, source, type)
            if (useCopy) {
                source.copyTo(target, *options)
            } else {
                FolderColors.duringFileOperation {
                    source.moveTo(target, *options)
                    FolderColors.move(source, target)
                }
            }
            transferInfo.incrementTransferredFileCount()
            postCopyMoveNotification(transferInfo, source, type)
        } catch (e: FileAlreadyExistsException) {
            val sourceFile = source.loadFileItem()
            val targetFile = target.loadFileItem()
            val sourceIsDirectory = sourceFile.attributesNoFollowLinks.isDirectory
            val targetIsDirectory = targetFile.attributesNoFollowLinks.isDirectory
            val isMerge = sourceIsDirectory && targetIsDirectory
            val canReplace = FileJobConflictDialogFragment.isReplaceable(
                sourceIsDirectory, targetIsDirectory
            )
            if (!isMerge && !canReplace && actionAllInfo.skipTypeMismatch) {
                transferInfo.skipFile(source)
                postCopyMoveNotification(transferInfo, source, type)
                return false
            }
            if (isMerge && actionAllInfo.merge) {
                transferInfo.addTransferredFile(target)
                postCopyMoveNotification(transferInfo, source, type)
                return true
            } else if (canReplace && actionAllInfo.replace) {
                replaceExisting = true
                retry = true
                continue
            } else if ((isMerge && actionAllInfo.skipMerge)
                || (canReplace && actionAllInfo.skipReplace)) {
                transferInfo.skipFile(source)
                postCopyMoveNotification(transferInfo, source, type)
                return false
            }
            val result = showConflictDialog(sourceFile, targetFile, type)
            return when (result.action) {
                FileJobConflictAction.MERGE_OR_REPLACE -> {
                    if (result.isAll) {
                        if (isMerge) {
                            actionAllInfo.merge = true
                        } else if (canReplace) {
                            actionAllInfo.replace = true
                        }
                    }
                    if (isMerge) {
                        transferInfo.addTransferredFile(target)
                        postCopyMoveNotification(transferInfo, source, type)
                        true
                    } else if (canReplace) {
                        replaceExisting = true
                        retry = true
                        continue
                    } else {
                        transferInfo.skipFile(source)
                        postCopyMoveNotification(transferInfo, source, type)
                        false
                    }
                }
                FileJobConflictAction.RENAME -> {
                    target = target.resolveSibling(result.name)
                    onRenamed(target)
                    retry = true
                    continue
                }
                FileJobConflictAction.SKIP -> {
                    if (result.isAll) {
                        when {
                            isMerge -> actionAllInfo.skipMerge = true
                            canReplace -> actionAllInfo.skipReplace = true
                            else -> actionAllInfo.skipTypeMismatch = true
                        }
                    }
                    transferInfo.skipFile(source)
                    postCopyMoveNotification(transferInfo, source, type)
                    false
                }
                FileJobConflictAction.CANCELED -> {
                    transferInfo.skipFile(source)
                    postCopyMoveNotification(transferInfo, source, type)
                    false
                }
                FileJobConflictAction.CANCEL -> throw InterruptedIOException()
            }
        } catch (e: InvalidFileNameException) {
            // TODO: Prompt invalid name.
            if (false) {
                retry = true
                continue
            }
            throw e
        } catch (e: InterruptedIOException) {
            throw e
        } catch (e: IOException) {
            e.printStackTrace()
            if (actionAllInfo.skipCopyMoveError) {
                transferInfo.skipFile(source)
                postCopyMoveNotification(transferInfo, source, type)
                return false
            }
            if (e is UserActionRequiredException) {
                val result = showUserAction(e)
                if (result) {
                    retry = true
                    continue
                }
            }
            val result = showErrorDialog(
                getString(
                    type.getResourceId(
                        R.string.file_job_copy_error_title_format,
                        R.string.file_job_extract_error_title_format,
                        R.string.file_job_move_error_title_format
                    ), getFileName(source)
                ),
                getString(
                    type.getResourceId(
                        R.string.file_job_copy_error_message_format,
                        R.string.file_job_extract_error_message_format,
                        R.string.file_job_move_error_message_format
                    ), getFileName(targetParent), e.toString()
                ),
                getReadOnlyFileStore(target, e),
                true,
                getString(R.string.retry),
                getString(R.string.skip),
                getString(android.R.string.cancel)
            )
            return when (result.action) {
                FileJobErrorAction.POSITIVE -> {
                    retry = true
                    continue
                }
                FileJobErrorAction.NEGATIVE -> {
                    if (result.isAll) {
                        actionAllInfo.skipCopyMoveError = true
                    }
                    transferInfo.skipFile(source)
                    postCopyMoveNotification(transferInfo, source, type)
                    false
                }
                FileJobErrorAction.CANCELED -> {
                    transferInfo.skipFile(source)
                    postCopyMoveNotification(transferInfo, source, type)
                    false
                }
                FileJobErrorAction.NEUTRAL -> throw InterruptedIOException()
            }
        }
    } while (retry)
    return true
}

private fun FileJob.postCopyMoveNotification(
    transferInfo: TransferInfo,
    currentSource: Path,
    type: CopyMoveType
) {
    postTransferSizeNotification(
        transferInfo, currentSource, type.getResourceId(
            R.string.file_job_copy_notification_title_one_format,
            R.string.file_job_extract_notification_title_one_format,
            R.string.file_job_move_notification_title_one_format
        ), type.getResourceId(
            R.plurals.file_job_copy_notification_title_multiple_format,
            R.plurals.file_job_extract_notification_title_multiple_format,
            R.plurals.file_job_move_notification_title_multiple_format
        )
    )
}

class InstallApkJob(private val file: Path) : FileJob() {
    override fun run() {
        open(
            file, "install", R.string.file_install_apk_from_background_title_format,
            R.string.file_install_apk_from_background_text
        ) { file ->
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                file.fileProviderUri
            } else {
                // PackageInstaller only supports file URI before N.
                Uri.fromFile(file.toFile())
            }
            uri.createInstallPackageIntent()
        }
    }
}

class OpenFileJob(
    private val file: Path,
    private val mimeType: MimeType,
    private val withChooser: Boolean
) : FileJob() {
    override fun run() {
        open(
            file, "open", R.string.file_open_from_background_title_format,
            R.string.file_open_from_background_text
        ) { file ->
            file.fileProviderUri.createViewIntent(mimeType)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                .apply {
                    extraPath = file
                    // The same viewers as for a file outside an archive (FileListFragment.openFileWithIntent), so an
                    // entry of a ZIP does not end in the system's "Open with" (#304).
                    if (!withChooser && mimeType.isImage) {
                        setClass(service, ImageViewerActivity::class.java)
                        ImageViewerActivity.putExtras(this, listOf(file), 0)
                    } else if (!withChooser && mimeType.isPlayableAudio) {
                        setClass(service, AudioPlayerActivity::class.java)
                        AudioPlayerActivity.putExtras(this, listOf(file), 0)
                    } else if (!withChooser && mimeType.isVideo) {
                        setClass(service, VideoPlayerActivity::class.java)
                        VideoPlayerActivity.putExtras(this, listOf(file), 0)
                    } else if (!withChooser && mimeType.value == "application/pdf") {
                        setClass(service, PdfViewerActivity::class.java)
                    } else if (!withChooser && mimeType.isTextEditorType()) {
                        setClass(service, TextEditorInternalActivity::class.java)
                    }
                }
                .let {
                    if (withChooser) {
                        val initialIntents = mutableListOf(
                            OpenFileAsDialogActivity::class.createIntent()
                                .putArgs(OpenFileAsDialogFragment.Args(file))
                        )
                        if (mimeType.isTextEditorType()) {
                            initialIntents += Intent(it)
                                .setClass(service, TextEditorInternalActivity::class.java)
                        }
                        it.withChooser(*initialIntents.toTypedArray()).withoutExportedTextEditor(service)
                    } else {
                        it
                    }
                }
        }
    }
}

// Private cache: files in the external cache are readable by other apps and outlive the job.
private val FileJob.cacheDirectory: File
    get() = service.cacheDir

internal const val OPEN_CACHE_MAX_AGE_MILLIS = 60 * 60 * 1000L

internal fun deleteStaleCacheEntries(directory: File, now: Long, maxAgeMillis: Long) {
    directory.listFiles()?.forEach {
        if (now - it.lastModified() > maxAgeMillis) {
            it.deleteRecursively()
        }
    }
}

@Throws(IOException::class)
private fun FileJob.open(
    file: Path,
    cacheKind: String,
    @StringRes notificationTitleFormatRes: Int,
    @StringRes notificationTextRes: Int,
    intentCreator: (Path) -> Intent
) {
    val targetFile = copyToOpenCache(file, newOpenCacheFolder(cacheKind)) ?: return
    BackgroundActivityStarter.startActivity(
        intentCreator(targetFile), getString(notificationTitleFormatRes, getTargetFileName(file)),
        getString(notificationTextRes), service
    )
}

/**
 * A folder of its own in the open cache for one job: what the job hands to another app has a name nobody can guess,
 * cannot overwrite what an earlier job handed out, and ages on its own. The stale ones are swept once, here.
 */
@Throws(IOException::class)
private fun FileJob.newOpenCacheFolder(kind: String): Path {
    val openCache = File(cacheDirectory, AppPrivateStorage.OPEN_CACHE_DIRECTORY)
    deleteStaleCacheEntries(openCache, System.currentTimeMillis(), OPEN_CACHE_MAX_AGE_MILLIS)
    return Paths.get(File(openCache, "$kind-${UUID.randomUUID()}").path).also { it.createDirectories() }
}

/** Copies [file] into [cacheDirectory] (inside the open cache) and returns the copy, or null if cancelled. */
@Throws(IOException::class)
private fun FileJob.copyToOpenCache(file: Path, cacheDirectory: Path): Path? {
    val isExtract = file.isArchivePath
    val scanInfo = scan(
        file, if (isExtract) {
            R.plurals.file_job_extract_scan_notification_title_format
        } else {
            R.plurals.file_job_copy_scan_notification_title_format
        }
    )
    cacheDirectory.createDirectories()
    val targetFileName = getTargetFileName(file)
    val targetFile = cacheDirectory.resolveForeign(targetFileName)
    val transferInfo = TransferInfo(scanInfo, cacheDirectory)
    val actionAllInfo = ActionAllInfo(replace = true)
    val copied = copy(file, targetFile, isExtract, transferInfo, actionAllInfo)
    return if (copied) targetFile else null
}

/**
 * Shares files. The provider refuses archive entries, so those are copied to the open cache first and the copy is
 * shared. Each file gets its own sub folder there: entries from different archives can have the same name.
 */
class ShareFileJob(
    private val files: List<Path>,
    private val mimeTypes: List<MimeType>
) : FileJob() {
    override fun run() {
        val folder by lazy { newOpenCacheFolder("share") }
        val shared = files.mapIndexed { index, file ->
            if (file.isArchivePath) {
                copyToOpenCache(file, folder.resolve(index.toString())) ?: return
            } else {
                file
            }
        }
        val intent = shared.map { it.fileProviderUri }.createSendStreamIntent(mimeTypes).withChooser()
        BackgroundActivityStarter.startActivity(
            intent, getString(R.string.file_share_from_background_title_format, getTargetFileName(files.first())),
            getString(R.string.file_share_from_background_text), service
        )
    }
}

class RenameFileJob(private val path: Path, private val newName: String) : FileJob() {
    @Throws(IOException::class)
    override fun run() {
        val newPath = path.resolveSibling(newName)
        rename(path, newPath)
    }
}

@Throws(IOException::class)
private fun FileJob.rename(path: Path, newPath: Path) {
    var retry: Boolean
    do {
        retry = false
        try {
            moveAtomically(path, newPath)
        } catch (e: InterruptedIOException) {
            throw e
        } catch (e: IOException) {
            e.printStackTrace()
            if (e is UserActionRequiredException) {
                val result = showUserAction(e)
                if (result) {
                    retry = true
                    continue
                }
            }
            val result = showErrorDialog(
                getString(R.string.file_job_rename_error_title_format, getFileName(path)),
                getString(
                    R.string.file_job_rename_error_message_format, getFileName(newPath),
                    e.toString()
                ),
                getReadOnlyFileStore(path, e),
                false,
                getString(R.string.retry),
                getString(android.R.string.cancel),
                null
            )
            when (result.action) {
                FileJobErrorAction.POSITIVE -> {
                    retry = true
                    continue
                }
                FileJobErrorAction.NEGATIVE, FileJobErrorAction.CANCELED ->
                    throw InterruptedIOException()
                else -> throw AssertionError(result.action)
            }
        }
    } while (retry)
}

class RestoreFileSeLinuxContextJob(
    private val path: Path,
    private val recursive: Boolean
) : FileJob() {
    @Throws(IOException::class)
    override fun run() {
        val scanInfo = scan(
            path, recursive,
            R.plurals.file_job_restore_selinux_context_scan_notification_title_format
        )
        val transferInfo = TransferInfo(scanInfo, null)
        val actionAllInfo = ActionAllInfo()
        walkFileTreeForSettingAttributes(path, recursive, object : SimpleFileVisitor<Path>() {
            @Throws(IOException::class)
            override fun preVisitDirectory(
                directory: Path,
                attributes: BasicFileAttributes
            ): FileVisitResult = visitFile(directory, attributes)

            @Throws(IOException::class)
            override fun visitFile(file: Path, attributes: BasicFileAttributes): FileVisitResult {
                restoreSeLinuxContext(file, !attributes.isSymbolicLink, transferInfo, actionAllInfo)
                throwIfInterrupted()
                return FileVisitResult.CONTINUE
            }

            @Throws(IOException::class)
            override fun visitFileFailed(file: Path, exception: IOException): FileVisitResult {
                // TODO: Prompt retry, skip, skip-all or abort.
                return super.visitFileFailed(file, exception)
            }

            @Throws(IOException::class)
            override fun postVisitDirectory(
                directory: Path,
                exception: IOException?
            ): FileVisitResult {
                // TODO: Prompt retry, skip, skip-all or abort.
                return super.postVisitDirectory(directory, exception)
            }
        })
    }
}

@Throws(IOException::class)
private fun FileJob.restoreSeLinuxContext(
    path: Path,
    followLinks: Boolean,
    transferInfo: TransferInfo,
    actionAllInfo: ActionAllInfo
) {
    var retry: Boolean
    do {
        retry = false
        try {
            val options = if (followLinks) arrayOf() else arrayOf(LinkOption.NOFOLLOW_LINKS)
            path.restoreSeLinuxContext(*options)
            transferInfo.incrementTransferredFileCount()
            postRestoreSeLinuxContextNotification(transferInfo, path)
        } catch (e: InterruptedIOException) {
            throw e
        } catch (e: IOException) {
            e.printStackTrace()
            if (actionAllInfo.skipRestoreSeLinuxContextError) {
                transferInfo.skipFileIgnoringSize()
                postRestoreSeLinuxContextNotification(transferInfo, path)
                return
            }
            if (e is UserActionRequiredException) {
                val result = showUserAction(e)
                if (result) {
                    retry = true
                    continue
                }
            }
            val result = showErrorDialog(
                getString(R.string.file_job_restore_selinux_context_error_title),
                getString(
                    R.string.file_job_restore_selinux_context_error_message_format,
                    getFileName(path), e.toString()
                ),
                getReadOnlyFileStore(path, e),
                true,
                getString(R.string.retry),
                getString(R.string.skip),
                getString(android.R.string.cancel)
            )
            when (result.action) {
                FileJobErrorAction.POSITIVE -> {
                    retry = true
                    continue
                }
                FileJobErrorAction.NEGATIVE -> {
                    if (result.isAll) {
                        actionAllInfo.skipRestoreSeLinuxContextError = true
                    }
                    transferInfo.skipFileIgnoringSize()
                    postRestoreSeLinuxContextNotification(transferInfo, path)
                    return
                }
                FileJobErrorAction.CANCELED -> {
                    transferInfo.skipFileIgnoringSize()
                    postRestoreSeLinuxContextNotification(transferInfo, path)
                    return
                }
                FileJobErrorAction.NEUTRAL -> throw InterruptedIOException()
                else -> throw AssertionError(result.action)
            }
        }
    } while (retry)
}

private fun FileJob.postRestoreSeLinuxContextNotification(
    transferInfo: TransferInfo,
    currentPath: Path
) {
    postTransferCountNotification(
        transferInfo, currentPath,
        R.string.file_job_restore_selinux_context_notification_title_one_format,
        R.plurals.file_job_restore_selinux_context_notification_title_multiple_format
    )
}

class SaveFileJob(private val source: Path, private val target: Path) : FileJob() {
    @Throws(IOException::class)
    override fun run() {
        // The source comes from another app's intent; look once more right before the copy.
        if (service.isAppPrivatePath(source)) {
            throw java8.nio.file.AccessDeniedException(source.toString())
        }
        save(source, target)
    }
}

@Throws(IOException::class)
private fun FileJob.save(source: Path, target: Path) {
    val scanInfo = scan(source, R.plurals.file_job_copy_scan_notification_title_format)
    val targetParent = target.parent
    val transferInfo = TransferInfo(scanInfo, targetParent)
    val actionAllInfo = ActionAllInfo(replace = true)
    val copied = copy(source, target, false, transferInfo, actionAllInfo)
    if (!copied) {
        return
    }
    showToast(
        getString(R.string.save_as_success_format, getFileName(target), getFileName(targetParent))
    )
}

class SetFileGroupJob(
    private val path: Path,
    private val group: PosixGroup,
    private val recursive: Boolean
) : FileJob() {
    @Throws(IOException::class)
    override fun run() {
        val scanInfo = scan(
            path, recursive, R.plurals.file_job_set_group_scan_notification_title_format
        )
        val transferInfo = TransferInfo(scanInfo, null)
        val actionAllInfo = ActionAllInfo()
        walkFileTreeForSettingAttributes(path, recursive, object : SimpleFileVisitor<Path>() {
            @Throws(IOException::class)
            override fun preVisitDirectory(
                directory: Path,
                attributes: BasicFileAttributes
            ): FileVisitResult = visitFile(directory, attributes)

            @Throws(IOException::class)
            override fun visitFile(file: Path, attributes: BasicFileAttributes): FileVisitResult {
                setGroup(file, group, !attributes.isSymbolicLink, transferInfo, actionAllInfo)
                throwIfInterrupted()
                return FileVisitResult.CONTINUE
            }

            @Throws(IOException::class)
            override fun visitFileFailed(file: Path, exception: IOException): FileVisitResult {
                // TODO: Prompt retry, skip, skip-all or abort.
                return super.visitFileFailed(file, exception)
            }

            @Throws(IOException::class)
            override fun postVisitDirectory(
                directory: Path,
                exception: IOException?
            ): FileVisitResult {
                // TODO: Prompt retry, skip, skip-all or abort.
                return super.postVisitDirectory(directory, exception)
            }
        })
    }
}

@Throws(IOException::class)
private fun FileJob.setGroup(
    path: Path,
    group: PosixGroup,
    followLinks: Boolean,
    transferInfo: TransferInfo,
    actionAllInfo: ActionAllInfo
) {
    var retry: Boolean
    do {
        retry = false
        try {
            val options = if (followLinks) arrayOf() else arrayOf(LinkOption.NOFOLLOW_LINKS)
            path.setGroup(group, *options)
            transferInfo.incrementTransferredFileCount()
            postSetGroupNotification(transferInfo, path)
        } catch (e: InterruptedIOException) {
            throw e
        } catch (e: IOException) {
            e.printStackTrace()
            if (actionAllInfo.skipSetGroupError) {
                transferInfo.skipFileIgnoringSize()
                postSetGroupNotification(transferInfo, path)
                return
            }
            if (e is UserActionRequiredException) {
                val result = showUserAction(e)
                if (result) {
                    retry = true
                    continue
                }
            }
            val result = showErrorDialog(
                getString(R.string.file_job_set_group_error_title_format, getFileName(path)),
                getString(
                    R.string.file_job_set_group_error_message_format, getPrincipalName(group),
                    e.toString()
                ),
                getReadOnlyFileStore(path, e),
                true,
                getString(R.string.retry),
                getString(R.string.skip),
                getString(android.R.string.cancel)
            )
            when (result.action) {
                FileJobErrorAction.POSITIVE -> {
                    retry = true
                    continue
                }
                FileJobErrorAction.NEGATIVE -> {
                    if (result.isAll) {
                        actionAllInfo.skipSetGroupError = true
                    }
                    transferInfo.skipFileIgnoringSize()
                    postSetGroupNotification(transferInfo, path)
                    return
                }
                FileJobErrorAction.CANCELED -> {
                    transferInfo.skipFileIgnoringSize()
                    postSetGroupNotification(transferInfo, path)
                    return
                }
                FileJobErrorAction.NEUTRAL -> throw InterruptedIOException()
                else -> throw AssertionError(result.action)
            }
        }
    } while (retry)
}

private fun FileJob.postSetGroupNotification(transferInfo: TransferInfo, currentPath: Path) {
    postTransferCountNotification(
        transferInfo, currentPath, R.string.file_job_set_group_notification_title_one_format,
        R.plurals.file_job_set_group_notification_title_multiple_format
    )
}

class SetFileModeJob(
    private val path: Path,
    private val mode: Set<PosixFileModeBit>,
    private val recursive: Boolean,
    private val uppercaseX: Boolean
) : FileJob() {
    @Throws(IOException::class)
    override fun run() {
        val scanInfo = scan(
            path, recursive, R.plurals.file_job_set_mode_scan_notification_title_format
        )
        val transferInfo = TransferInfo(scanInfo, null)
        val actionAllInfo = ActionAllInfo()
        walkFileTreeForSettingAttributes(path, recursive, object : SimpleFileVisitor<Path>() {
            @Throws(IOException::class)
            override fun preVisitDirectory(
                directory: Path,
                attributes: BasicFileAttributes
            ): FileVisitResult = visitFile(directory, attributes)

            @Throws(IOException::class)
            override fun visitFile(file: Path, attributes: BasicFileAttributes): FileVisitResult {
                if (attributes.isSymbolicLink) {
                    // We cannot set mode on symbolic links.
                    transferInfo.skipFileIgnoringSize()
                    return FileVisitResult.CONTINUE
                }
                // The file may actually be a directory if we are not entering it.
                val mode = if (!attributes.isDirectory) getFileMode(file) else mode
                setMode(file, mode, transferInfo, actionAllInfo)
                throwIfInterrupted()
                return FileVisitResult.CONTINUE
            }

            @Throws(IOException::class)
            override fun visitFileFailed(file: Path, exception: IOException): FileVisitResult {
                // TODO: Prompt retry, skip, skip-all or abort.
                return super.visitFileFailed(file, exception)
            }

            @Throws(IOException::class)
            override fun postVisitDirectory(
                directory: Path,
                exception: IOException?
            ): FileVisitResult {
                // TODO: Prompt retry, skip, skip-all or abort.
                return super.postVisitDirectory(directory, exception)
            }
        })
    }

    @Throws(IOException::class)
    private fun getFileMode(file: Path): Set<PosixFileModeBit> {
        if (file == path || !uppercaseX) {
            return mode
        }
        val mode = mode.toEnumSet()
        val currentMode = file.getMode(LinkOption.NOFOLLOW_LINKS)!!
        if (PosixFileModeBit.OWNER_EXECUTE !in currentMode) {
            mode -= PosixFileModeBit.OWNER_EXECUTE
        }
        if (PosixFileModeBit.GROUP_EXECUTE !in currentMode) {
            mode -= PosixFileModeBit.GROUP_EXECUTE
        }
        if (PosixFileModeBit.OTHERS_EXECUTE !in currentMode) {
            mode -= PosixFileModeBit.OTHERS_EXECUTE
        }
        return mode
    }
}

@Throws(IOException::class)
private fun FileJob.setMode(
    path: Path,
    mode: Set<PosixFileModeBit>,
    transferInfo: TransferInfo,
    actionAllInfo: ActionAllInfo
) {
    var retry: Boolean
    do {
        retry = false
        try {
            // This will always follow symbolic links.
            path.setMode(mode)
            transferInfo.incrementTransferredFileCount()
            postSetModeNotification(transferInfo, path)
        } catch (e: InterruptedIOException) {
            throw e
        } catch (e: IOException) {
            e.printStackTrace()
            if (actionAllInfo.skipSetModeError) {
                transferInfo.skipFileIgnoringSize()
                postSetModeNotification(transferInfo, path)
                return
            }
            if (e is UserActionRequiredException) {
                val result = showUserAction(e)
                if (result) {
                    retry = true
                    continue
                }
            }
            val result = showErrorDialog(
                getString(R.string.file_job_set_mode_error_title_format, getFileName(path)),
                getString(
                    R.string.file_job_set_mode_error_message_format, mode.toModeString(),
                    e.toString()
                ),
                getReadOnlyFileStore(path, e),
                true,
                getString(R.string.retry),
                getString(R.string.skip),
                getString(android.R.string.cancel)
            )
            when (result.action) {
                FileJobErrorAction.POSITIVE -> {
                    retry = true
                    continue
                }
                FileJobErrorAction.NEGATIVE -> {
                    if (result.isAll) {
                        actionAllInfo.skipSetModeError = true
                    }
                    transferInfo.skipFileIgnoringSize()
                    postSetModeNotification(transferInfo, path)
                    return
                }
                FileJobErrorAction.CANCELED -> {
                    transferInfo.skipFileIgnoringSize()
                    postSetModeNotification(transferInfo, path)
                    return
                }
                FileJobErrorAction.NEUTRAL -> throw InterruptedIOException()
                else -> throw AssertionError(result.action)
            }
        }
    } while (retry)
}

private fun FileJob.postSetModeNotification(transferInfo: TransferInfo, currentPath: Path) {
    postTransferCountNotification(
        transferInfo, currentPath, R.string.file_job_set_mode_notification_title_one_format,
        R.plurals.file_job_set_mode_notification_title_multiple_format
    )
}

class SetFileOwnerJob(
    private val path: Path,
    private val owner: PosixUser,
    private val recursive: Boolean
) : FileJob() {
    @Throws(IOException::class)
    override fun run() {
        val scanInfo = scan(
            path, recursive, R.plurals.file_job_set_owner_scan_notification_title_format
        )
        val transferInfo = TransferInfo(scanInfo, null)
        val actionAllInfo = ActionAllInfo()
        walkFileTreeForSettingAttributes(path, recursive, object : SimpleFileVisitor<Path>() {
            @Throws(IOException::class)
            override fun preVisitDirectory(
                directory: Path,
                attributes: BasicFileAttributes
            ): FileVisitResult = visitFile(directory, attributes)

            @Throws(IOException::class)
            override fun visitFile(file: Path, attributes: BasicFileAttributes): FileVisitResult {
                setOwner(file, owner, !attributes.isSymbolicLink, transferInfo, actionAllInfo)
                throwIfInterrupted()
                return FileVisitResult.CONTINUE
            }

            @Throws(IOException::class)
            override fun visitFileFailed(file: Path, exception: IOException): FileVisitResult {
                // TODO: Prompt retry, skip, skip-all or abort.
                return super.visitFileFailed(file, exception)
            }

            @Throws(IOException::class)
            override fun postVisitDirectory(
                directory: Path,
                exception: IOException?
            ): FileVisitResult {
                // TODO: Prompt retry, skip, skip-all or abort.
                return super.postVisitDirectory(directory, exception)
            }
        })
    }
}

@Throws(IOException::class)
private fun FileJob.setOwner(
    path: Path,
    owner: PosixUser,
    followLinks: Boolean,
    transferInfo: TransferInfo,
    actionAllInfo: ActionAllInfo
) {
    var retry: Boolean
    do {
        retry = false
        try {
            val options = if (followLinks) arrayOf() else arrayOf(LinkOption.NOFOLLOW_LINKS)
            path.setOwner(owner, *options)
            transferInfo.incrementTransferredFileCount()
            postSetOwnerNotification(transferInfo, path)
        } catch (e: InterruptedIOException) {
            throw e
        } catch (e: IOException) {
            e.printStackTrace()
            if (actionAllInfo.skipSetOwnerError) {
                transferInfo.skipFileIgnoringSize()
                postSetOwnerNotification(transferInfo, path)
                return
            }
            if (e is UserActionRequiredException) {
                val result = showUserAction(e)
                if (result) {
                    retry = true
                    continue
                }
            }
            val result = showErrorDialog(
                getString(R.string.file_job_set_owner_error_title_format, getFileName(path)),
                getString(
                    R.string.file_job_set_owner_error_message_format, getPrincipalName(owner),
                    e.toString()
                ),
                getReadOnlyFileStore(path, e),
                true,
                getString(R.string.retry),
                getString(R.string.skip),
                getString(android.R.string.cancel)
            )
            when (result.action) {
                FileJobErrorAction.POSITIVE -> {
                    retry = true
                    continue
                }
                FileJobErrorAction.NEGATIVE -> {
                    if (result.isAll) {
                        actionAllInfo.skipSetOwnerError = true
                    }
                    transferInfo.skipFileIgnoringSize()
                    postSetOwnerNotification(transferInfo, path)
                    return
                }
                FileJobErrorAction.CANCELED -> {
                    transferInfo.skipFileIgnoringSize()
                    postSetOwnerNotification(transferInfo, path)
                    return
                }
                FileJobErrorAction.NEUTRAL -> throw InterruptedIOException()
                else -> throw AssertionError(result.action)
            }
        }
    } while (retry)
}

private fun FileJob.postSetOwnerNotification(transferInfo: TransferInfo, currentPath: Path) {
    postTransferCountNotification(
        transferInfo, currentPath, R.string.file_job_set_owner_notification_title_one_format,
        R.plurals.file_job_set_owner_notification_title_multiple_format
    )
}

private fun FileJob.getPrincipalName(principal: PosixPrincipal): String =
    principal.name ?: principal.id.toString()

class SetFileSeLinuxContextJob(
    private val path: Path,
    private val seLinuxContext: String,
    private val recursive: Boolean
) : FileJob() {
    @Throws(IOException::class)
    override fun run() {
        val scanInfo = scan(
            path, recursive, R.plurals.file_job_set_selinux_context_scan_notification_title_format
        )
        val transferInfo = TransferInfo(scanInfo, null)
        val actionAllInfo = ActionAllInfo()
        walkFileTreeForSettingAttributes(path, recursive, object : SimpleFileVisitor<Path>() {
            @Throws(IOException::class)
            override fun preVisitDirectory(
                directory: Path,
                attributes: BasicFileAttributes
            ): FileVisitResult = visitFile(directory, attributes)

            @Throws(IOException::class)
            override fun visitFile(
                file: Path,
                attributes: BasicFileAttributes
            ): FileVisitResult {
                setSeLinuxContext(
                    file, seLinuxContext, !attributes.isSymbolicLink, transferInfo, actionAllInfo
                )
                throwIfInterrupted()
                return FileVisitResult.CONTINUE
            }

            @Throws(IOException::class)
            override fun visitFileFailed(file: Path, exception: IOException): FileVisitResult {
                // TODO: Prompt retry, skip, skip-all or abort.
                return super.visitFileFailed(file, exception)
            }

            @Throws(IOException::class)
            override fun postVisitDirectory(
                directory: Path,
                exception: IOException?
            ): FileVisitResult {
                // TODO: Prompt retry, skip, skip-all or abort.
                return super.postVisitDirectory(directory, exception)
            }
        })
    }
}

@Throws(IOException::class)
private fun FileJob.setSeLinuxContext(
    path: Path,
    seLinuxContext: String,
    followLinks: Boolean,
    transferInfo: TransferInfo,
    actionAllInfo: ActionAllInfo
) {
    var retry: Boolean
    do {
        retry = false
        try {
            val options = if (followLinks) arrayOf() else arrayOf(LinkOption.NOFOLLOW_LINKS)
            path.setSeLinuxContext(seLinuxContext.toByteString(), *options)
            transferInfo.incrementTransferredFileCount()
            postSetSeLinuxContextNotification(transferInfo, path)
        } catch (e: InterruptedIOException) {
            throw e
        } catch (e: IOException) {
            e.printStackTrace()
            if (actionAllInfo.skipSetSeLinuxContextError) {
                transferInfo.skipFileIgnoringSize()
                postSetSeLinuxContextNotification(transferInfo, path)
                return
            }
            if (e is UserActionRequiredException) {
                val result = showUserAction(e)
                if (result) {
                    retry = true
                    continue
                }
            }
            val result = showErrorDialog(
                getString(
                    R.string.file_job_set_selinux_context_error_title_format, getFileName(path)
                ),
                getString(
                    R.string.file_job_set_selinux_context_error_message_format, seLinuxContext,
                    e.toString()
                ),
                getReadOnlyFileStore(path, e),
                true,
                getString(R.string.retry),
                getString(R.string.skip),
                getString(android.R.string.cancel)
            )
            when (result.action) {
                FileJobErrorAction.POSITIVE -> {
                    retry = true
                    continue
                }
                FileJobErrorAction.NEGATIVE -> {
                    if (result.isAll) {
                        actionAllInfo.skipSetSeLinuxContextError = true
                    }
                    transferInfo.skipFileIgnoringSize()
                    postSetSeLinuxContextNotification(transferInfo, path)
                    return
                }
                FileJobErrorAction.CANCELED -> {
                    transferInfo.skipFileIgnoringSize()
                    postSetSeLinuxContextNotification(transferInfo, path)
                    return
                }
                FileJobErrorAction.NEUTRAL -> throw InterruptedIOException()
                else -> throw AssertionError(result.action)
            }
        }
    } while (retry)
}

private fun FileJob.postSetSeLinuxContextNotification(
    transferInfo: TransferInfo,
    currentPath: Path
) {
    postTransferCountNotification(
        transferInfo, currentPath,
        R.string.file_job_set_selinux_context_notification_title_one_format,
        R.plurals.file_job_set_selinux_context_notification_title_multiple_format
    )
}

class WriteFileJob(
    private val file: Path,
    private val content: ByteArray,
    private val listener: ((Boolean) -> Unit)?,
    private val externalFileStorageRoots: List<String>? = null,
    /** [writeStamp] of the file when it was read; another one means it changed since. */
    private val loadedStamp: Pair<FileTime, Long>? = null
) : FileJob() {
    @Throws(IOException::class)
    override fun run() {
        var successful = false
        try {
            successful = (loadedStamp == null || file.writeStamp() == loadedStamp ||
                confirmOverwriteChanged(file)) && write(file, content, externalFileStorageRoots)
        } finally {
            listener?.let { mainExecutor.execute { it(successful) } }
        }
    }
}

/** Modification time and size, to notice a file changed by another app; null when unreadable. */
internal fun Path.writeStamp(): Pair<FileTime, Long>? =
    try {
        readAttributes(BasicFileAttributes::class.java).let { it.lastModifiedTime() to it.size() }
    } catch (e: Exception) {
        null
    }

private fun FileJob.confirmOverwriteChanged(file: Path): Boolean =
    showErrorDialog(
        getString(R.string.file_job_write_changed_title),
        getString(R.string.file_job_write_changed_message_format, getFileName(file)),
        null,
        false,
        getString(R.string.replace),
        getString(android.R.string.cancel),
        null
    ).action == FileJobErrorAction.POSITIVE

/**
 * Runs [writeTemp], then [commit] to move the finished temporary file over the original, so a
 * failed write leaves the original as it was. [cleanup] removes the temporary file on every failure.
 */
@Throws(IOException::class)
internal fun writeReplacing(writeTemp: () -> Unit, commit: () -> Unit, cleanup: () -> Unit) {
    try {
        writeTemp()
        commit()
    } catch (e: Throwable) {
        try {
            cleanup()
        } catch (suppressed: Exception) {
            e.addSuppressed(suppressed)
        }
        throw e
    }
}

/**
 * Replaces a local file through a temporary file in its folder ([writeReplacing]). A link is
 * followed, so its target gets the text and the link stays; the file keeps its mode. A folder that
 * refuses new files may still hold a writable file: that one is written in place.
 */
@Throws(IOException::class)
internal fun writeLocalReplacing(file: Path, writeTo: (Path) -> Unit) {
    var target = file
    var links = 0
    // shortcut: at most 40 links, as the kernel follows; a longer chain replaces the 40th link.
    while (links++ < 40 && Files.isSymbolicLink(target)) {
        target = target.asByteStringListPath().resolveSibling(target.readSymbolicLinkByteString())
    }
    // A short fixed name: the file's own name plus a suffix can exceed the 255-byte limit.
    val temp = target.resolveSibling(".ordo-${UUID.randomUUID()}.tmp")
    try {
        temp.createFile()
    } catch (e: AccessDeniedException) {
        writeTo(target)
        return
    }
    writeReplacing(
        {
            writeTo(temp)
            try {
                target.getMode()?.let { temp.setMode(it) }
            } catch (e: IOException) {
            } catch (e: UnsupportedOperationException) {
                // Best effort: a file system without modes keeps its default.
            }
        },
        { temp.moveTo(target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING) },
        { temp.deleteIfExists() }
    )
}

@Throws(IOException::class)
private fun FileJob.write(
    file: Path,
    content: ByteArray,
    externalFileStorageRoots: List<String>?
): Boolean {
    val scanInfo = ScanInfo().apply {
        incrementFileCount()
        addToSize(content.size.toLong())
    }
    var retry: Boolean
    do {
        retry = false
        val transferInfo = TransferInfo(scanInfo, file)
        try {
            val writeTo = { path: Path ->
                path.newOutputStream().use { outputStream ->
                    ByteArrayInputStream(content).copyTo(outputStream, PROGRESS_INTERVAL_MILLIS) {
                        transferInfo.addToTransferredSize(it)
                        postWriteNotification(transferInfo)
                    }
                    postWriteNotification(transferInfo)
                }
            }
            if (externalFileStorageRoots != null) {
                writeExternalTextFile(file, content, externalFileStorageRoots, transferInfo)
            } else if (file.isLinuxPath) {
                writeLocalReplacing(file, writeTo)
            } else {
                writeTo(file)
            }
        } catch (e: InterruptedIOException) {
            throw e
        } catch (e: IOException) {
            e.printStackTrace()
            if (e is UserActionRequiredException) {
                val result = showUserAction(e)
                if (result) {
                    retry = true
                    continue
                }
            }
            val result = showErrorDialog(
                getString(R.string.file_job_write_error_title, getFileName(file)),
                getString(
                    R.string.file_job_write_error_message_format, getFileName(file), e.toString()
                ),
                getReadOnlyFileStore(file, e),
                false,
                getString(R.string.retry),
                getString(android.R.string.cancel),
                null
            )
            return when (result.action) {
                FileJobErrorAction.POSITIVE -> {
                    retry = true
                    continue
                }
                FileJobErrorAction.NEGATIVE, FileJobErrorAction.CANCELED -> false
                FileJobErrorAction.NEUTRAL -> throw InterruptedIOException()
            }
        }
    } while (retry)
    return true
}

private fun FileJob.writeExternalTextFile(
    file: Path,
    content: ByteArray,
    storageRoots: List<String>,
    transferInfo: TransferInfo
) {
    val parent = file.parent ?: throw IOException("External text file has no parent")
    val fileName = file.fileName.toString()
    if (fileName.isEmpty() || fileName == "." || fileName == ".." || '/' in fileName ||
        '\u0000' in fileName) throw IOException("Invalid external text file name")
    // Every later path goes through this one validated directory descriptor, never through the
    // original path again.
    // OsConstants has no O_DIRECTORY (its value differs per architecture): open without following a link, then
    // require a directory.
    val directory = openExternalTextDescriptor(
        parent.toString(), OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW, 0
    )
    directory.use {
        if (!OsConstants.S_ISDIR(Os.fstat(directory.fileDescriptor).st_mode)) {
            throw IOException("External text file's parent is not a directory")
        }
        validateExternalTextDescriptor(directory, storageRoots, "directory", true)
        val directoryPath = "/proc/self/fd/${directory.fd}"
        val tempPath = "$directoryPath/.ordo-${UUID.randomUUID()}.tmp"
        val temp = openExternalTextDescriptor(
            tempPath,
            OsConstants.O_CREAT or OsConstants.O_EXCL or OsConstants.O_WRONLY or
                OsConstants.O_NOFOLLOW,
            OsConstants.S_IRUSR or OsConstants.S_IWUSR or OsConstants.S_IRGRP or
                OsConstants.S_IWGRP
        )
        var renamed = false
        try {
            temp.use {
                validateExternalTextDescriptor(temp, storageRoots, "temporary file")
                FileOutputStream(temp.fileDescriptor).use { outputStream ->
                    ByteArrayInputStream(content).copyTo(
                        outputStream, PROGRESS_INTERVAL_MILLIS
                    ) {
                        transferInfo.addToTransferredSize(it)
                        postWriteNotification(transferInfo)
                    }
                    outputStream.flush()
                    try {
                        Os.fsync(temp.fileDescriptor)
                    } catch (e: ErrnoException) {
                        throw IOException("Cannot sync external text file", e)
                    }
                }
            }
            try {
                Os.rename(tempPath, "$directoryPath/$fileName")
            } catch (e: ErrnoException) {
                throw IOException("Cannot replace external text file", e)
            }
            renamed = true
            openExternalTextDescriptor(
                "$directoryPath/$fileName", OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW, 0
            ).use { validateExternalTextDescriptor(it, storageRoots, "saved file") }
            try {
                Os.fsync(directory.fileDescriptor)
            } catch (e: ErrnoException) {
                if (e.errno != OsConstants.EINVAL) throw IOException("Cannot sync directory", e)
            }
            postWriteNotification(transferInfo)
        } finally {
            if (!renamed) {
                try {
                    Os.remove(tempPath)
                } catch (_: ErrnoException) {
                }
            }
        }
    }
}

private fun openExternalTextDescriptor(path: String, flags: Int, mode: Int): ParcelFileDescriptor {
    val descriptor = try {
        Os.open(path, flags, mode)
    } catch (e: ErrnoException) {
        throw IOException("Cannot open external text path", e)
    }
    return try {
        ParcelFileDescriptor.dup(descriptor)
    } finally {
        try {
            Os.close(descriptor)
        } catch (_: ErrnoException) {
        }
    }
}

private fun validateExternalTextDescriptor(
    descriptor: ParcelFileDescriptor,
    storageRoots: List<String>,
    description: String,
    directory: Boolean = false
) {
    val target = try {
        File("/proc/self/fd/${descriptor.fd}").canonicalPath
    } catch (e: IOException) {
        throw IOException("Cannot resolve opened external text $description", e)
    }
    val validationTarget = if (directory) "$target/.ordo-validation" else target
    if (allowExternalTextEditorTarget(
            fileUri(validationTarget), storageRoots, emptySet(), isTrash = { Trash.rootOf(it) == null },
            canonicalize = { it }
        ) == null) {
        throw IOException("Opened external text $description left shared storage")
    }
}

private fun FileJob.postWriteNotification(transferInfo: TransferInfo) {
    if (!transferInfo.shouldPostNotification()) {
        return
    }
    val target = transferInfo.target!!
    val title = getString(R.string.file_job_write_notification_title_format, getFileName(target))
    val size = transferInfo.size
    val sizeString = size.asFileSize().formatHumanReadable(service)
    val transferredSize = transferInfo.transferredSize
    val transferredSizeString = transferredSize.asFileSize().formatHumanReadable(service)
    val text = getString(
        R.string.file_job_transfer_size_notification_text_one_format, transferredSizeString,
        sizeString
    )
    val max = size.toInt()
    val progress = transferredSize.toInt()
    postNotification(title, text, null, null, max, progress, false, true)
}

class RestoreTrashJob(private val entries: List<TrashEntry>) : FileJob() {
    private val renamed = mutableListOf<Pair<String, String>>()

    @Throws(IOException::class)
    override fun run() {
        try {
            for (entry in entries) {
                restore(entry)
                throwIfInterrupted()
            }
        } finally {
            // A free name was picked instead of overwriting: say so, or the file seems lost. One toast for all, as
            // Android drops queued toasts beyond five.
            when (renamed.size) {
                0 -> Unit
                1 -> showToast(getString(R.string.file_job_restore_renamed_format, renamed[0].first, renamed[0].second))
                else -> showToast(
                    getQuantityString(R.plurals.file_job_restore_renamed_count, renamed.size, renamed.size)
                )
            }
        }
    }

    @Throws(IOException::class)
    private fun restore(entry: TrashEntry) {
        while (true) {
            try {
                val target = Paths.get(Trash.restoreTarget(entry.originalPath) { File(it).exists() })
                target.parent?.createDirectories()
                synchronized(Trash.entryLock) {
                    moveAtomically(Paths.get(entry.file.path), target)
                    entry.infoFile.delete()
                }
                if (target.toString() != entry.originalPath) renamed += entry.name to target.fileName.toString()
                return
            } catch (e: InterruptedIOException) {
                throw e
            } catch (e: IOException) {
                e.printStackTrace()
                val result = showErrorDialog(
                    getString(R.string.file_job_restore_trash_error_title),
                    getString(
                        R.string.file_job_delete_error_message_format, entry.name, e.toString()
                    ),
                    null,
                    false,
                    getString(R.string.retry),
                    getString(R.string.skip),
                    getString(android.R.string.cancel)
                )
                when (result.action) {
                    FileJobErrorAction.POSITIVE -> continue
                    FileJobErrorAction.NEGATIVE, FileJobErrorAction.CANCELED -> return
                    FileJobErrorAction.NEUTRAL -> throw InterruptedIOException()
                    else -> throw AssertionError(result.action)
                }
            }
        }
    }
}

class MoveToVaultJob(private val paths: List<Path>) : FileJob() {
    @Throws(IOException::class)
    override fun run() {
        for ((index, path) in paths.withIndex()) {
            postNotification(
                getString(R.string.file_job_vault_move_notification_title), getFileName(path), null,
                null, paths.size, index, false, true
            )
            moveToVault(path)
            throwIfInterrupted()
        }
    }

    @Throws(IOException::class)
    private fun moveToVault(path: Path) {
        while (true) {
            try {
                val entry = path.newInputStream().use { Vault.store.add(path.toString(), it) }
                try {
                    path.delete()
                } catch (e: IOException) {
                    // The original stays, so the copy must go or the file would exist twice.
                    Vault.store.delete(entry)
                    throw e
                }
                return
            } catch (e: InterruptedIOException) {
                throw e
            } catch (e: IOException) {
                e.printStackTrace()
                val result = showErrorDialog(
                    getString(R.string.file_job_vault_error_title),
                    getString(
                        R.string.file_job_vault_error_message_format, getFileName(path),
                        e.toString()
                    ),
                    null,
                    false,
                    getString(R.string.retry),
                    getString(R.string.skip),
                    getString(android.R.string.cancel)
                )
                when (result.action) {
                    FileJobErrorAction.POSITIVE -> continue
                    FileJobErrorAction.NEGATIVE, FileJobErrorAction.CANCELED -> return
                    FileJobErrorAction.NEUTRAL -> throw InterruptedIOException()
                    else -> throw AssertionError(result.action)
                }
            }
        }
    }
}

class RestoreVaultJob(private val entries: List<VaultEntry>) : FileJob() {
    @Throws(IOException::class)
    override fun run() {
        for ((index, entry) in entries.withIndex()) {
            postNotification(
                getString(R.string.file_job_vault_restore_notification_title), entry.name, null,
                null, entries.size, index, false, true
            )
            restore(entry)
            throwIfInterrupted()
        }
    }

    @Throws(IOException::class)
    private fun restore(entry: VaultEntry) {
        while (true) {
            try {
                val target = Paths.get(Trash.restoreTarget(entry.originalPath) { File(it).exists() })
                target.parent?.createDirectories()
                // A kill during the copy must not leave a half file under the real name.
                val part = target.resolveSibling(".${target.fileName}.ordo-part")
                // A file or symlink already under that name is not ours: never cut, write through or delete it,
                // and never record it, or the cleanup after a kill would delete it.
                if (part.exists(LinkOption.NOFOLLOW_LINKS)) {
                    throw FileAlreadyExistsException(part.toString())
                }
                val journalPath = part.toJournalString()
                Vault.store.open(entry).use { input ->
                    partFileJournal?.record(journalPath)
                    var created = false
                    try {
                        part.newByteChannel(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use {
                            created = true
                            input.copyInterruptiblyTo(Channels.newOutputStream(it))
                            // The vault copy is deleted next, so the restored file must be on disk.
                            (it as? FileChannel)?.force(true)
                        }
                        part.moveTo(target)
                    } catch (e: IOException) {
                        if (created) {
                            part.deleteIfExists()
                        }
                        throw e
                    } finally {
                        partFileJournal?.forget(journalPath)
                    }
                }
                Vault.store.delete(entry)
                return
            } catch (e: InterruptedIOException) {
                throw e
            } catch (e: IOException) {
                e.printStackTrace()
                val result = showErrorDialog(
                    getString(R.string.file_job_restore_trash_error_title),
                    getString(
                        R.string.file_job_vault_error_message_format, entry.name, e.toString()
                    ),
                    null,
                    false,
                    getString(R.string.retry),
                    getString(R.string.skip),
                    getString(android.R.string.cancel)
                )
                when (result.action) {
                    FileJobErrorAction.POSITIVE -> continue
                    FileJobErrorAction.NEGATIVE, FileJobErrorAction.CANCELED -> return
                    FileJobErrorAction.NEUTRAL -> throw InterruptedIOException()
                    else -> throw AssertionError(result.action)
                }
            }
        }
    }
}

/** Checks every byte before confirmation, so an invalid archive cannot leave restored files. */
class RestorePreviewJob(
    private val source: Uri,
    private val password: String?
) : FileJob() {
    @Throws(IOException::class)
    override fun run() {
        try {
            postNotification(
                getString(R.string.restore_checking_title), null, null, null, 0, 0, true, true
            )
            val result = inspectArchive()
            throwIfInterrupted()
            postIfStillChecking(
                if (result.needsPassword) {
                    BackupStatus.RestoreNeedsPassword(source)
                } else {
                    BackupStatus.RestorePreview(
                        source, password, result.fileCount, result.size, result.vaultFileCount
                    )
                }
            )
        } catch (e: Exception) {
            if (e.isInterruptedFileJob()) {
                postIdleIfCurrent()
                return
            }
            e.printStackTrace()
            val passwordError = e.isArchivePasswordError()
            if (password == null && passwordError) {
                postIfStillChecking(BackupStatus.RestoreNeedsPassword(source))
            } else {
                postIfStillChecking(
                    BackupStatus.RestoreFailed(
                        source,
                        passwordError,
                        getString(
                            when {
                                passwordError -> R.string.restore_error_wrong_password
                                e is EmptyRestoreArchiveException && e.vaultFileCount > 0 ->
                                    R.string.restore_error_vault_only
                                e is EmptyRestoreArchiveException -> R.string.restore_error_empty
                                e is UnsafeRestoreArchiveException || e is IllegalArgumentException ||
                                    e is ArithmeticException -> R.string.restore_error_unsafe_archive
                                e is ArchiveException && e.cause is IOException ->
                                    R.string.restore_error_read_archive
                                e is ArchiveException || e is CorruptRestoreArchiveException ->
                                    R.string.restore_error_corrupt_archive
                                else -> R.string.restore_error_read_archive
                            }
                        ),
                        vaultSkipped = (e as? EmptyRestoreArchiveException)?.vaultFileCount ?: 0
                    )
                )
            }
        }
    }

    @Throws(IOException::class)
    private fun inspectArchive(): RestoreArchiveInfo {
        openRestoreChannel(source).use {
            ReadArchive(it, listOfNotNull(password)).use { archive ->
                var fileCount = 0
                var size = 0L
                var vaultFileCount = 0
                var sawEntry = false
                var isLegacyBackup = true
                while (true) {
                    throwIfInterrupted()
                    val entry = archive.readEntry(StandardCharsets.UTF_8) ?: break
                    if (!sawEntry) {
                        isLegacyBackup =
                            !isBackupFormatMarker(entry.name, entry.type == PosixFileType.DIRECTORY)
                    }
                    sawEntry = true
                    val entryPath = checkedRestoreEntryPath(entry, isLegacyBackup)
                    if (password == null && entry.isEncrypted) {
                        return RestoreArchiveInfo(0, 0, 0, true)
                    }
                    if (entry.type == PosixFileType.DIRECTORY) {
                        continue
                    }
                    if (entry.type != PosixFileType.REGULAR_FILE || entry.size < 0) {
                        throw UnsafeRestoreArchiveException()
                    }
                    if (entryPath.isVault) {
                        vaultFileCount = incrementRestoreCount(vaultFileCount)
                    } else {
                        fileCount = incrementRestoreCount(fileCount)
                        size = addRestoreSize(size, entry.size)
                    }
                    readAndVerifyEntry(archive, entry.size)
                }
                if (!sawEntry || fileCount == 0) {
                    throw EmptyRestoreArchiveException(vaultFileCount)
                }
                return RestoreArchiveInfo(fileCount, size, vaultFileCount, false)
            }
        }
    }

    private fun postIfStillChecking(status: BackupStatus) {
        val currentJobId = (BackupStatusLiveData.value as? BackupStatus.RestoreChecking)?.jobId
        if (screenStillShowsJob(currentJobId, id)) {
            BackupStatusLiveData.postValue(status)
        }
    }

    private fun postIdleIfCurrent() {
        val currentJobId = (BackupStatusLiveData.value as? BackupStatus.RestoreChecking)?.jobId
        if (currentJobId == null || screenStillShowsJob(currentJobId, id)) {
            BackupStatusLiveData.postValue(BackupStatus.Idle)
        }
    }
}

/** Restores only normal files from an archive that [RestorePreviewJob] already validated. */
class RestoreBackupJob(
    private val source: Uri,
    private val password: String?,
    private val expectedFileCount: Int,
    private val expectedSize: Long,
    private val vaultFileCount: Int
) : FileJob() {
    private var restored = 0
    private var skipped = 0
    private var failed = 0
    private var processedSize = 0L
    private var normalFileCount = 0
    private var seenVaultFileCount = 0
    private var lastProgressMillis = 0L

    @Throws(IOException::class)
    override fun run() {
        try {
            postProgress(0, null)
            openRestoreChannel(source).use {
                ReadArchive(it, listOfNotNull(password)).use { archive ->
                    var isFirstEntry = true
                    var isLegacyBackup = true
                    while (true) {
                        throwIfInterrupted()
                        val entry = archive.readEntry(StandardCharsets.UTF_8) ?: break
                        if (isFirstEntry) {
                            isFirstEntry = false
                            isLegacyBackup =
                                !isBackupFormatMarker(entry.name, entry.type == PosixFileType.DIRECTORY)
                        }
                        val entryPath = checkedRestoreEntryPath(entry, isLegacyBackup)
                        if (entry.type == PosixFileType.DIRECTORY) {
                            continue
                        }
                        if (entry.type != PosixFileType.REGULAR_FILE || entry.size < 0) {
                            throw UnsafeRestoreArchiveException()
                        }
                        if (entryPath.isVault) {
                            seenVaultFileCount = incrementRestoreCount(seenVaultFileCount)
                            readAndVerifyEntry(archive, entry.size)
                            continue
                        }
                        normalFileCount = incrementRestoreCount(normalFileCount)
                        if (normalFileCount > expectedFileCount) {
                            throw ChangedRestoreArchiveException()
                        }
                        restoreEntry(archive, entry, entryPath.relativePath)
                    }
                }
            }
            if (normalFileCount != expectedFileCount || processedSize != expectedSize ||
                seenVaultFileCount != vaultFileCount) {
                throw ChangedRestoreArchiveException()
            }
            throwIfInterrupted()
            val runningJobId = (BackupStatusLiveData.value as? BackupStatus.RestoreRunning)?.jobId
            if (screenStillShowsJob(runningJobId, id)) {
                BackupStatusLiveData.postValue(
                    BackupStatus.RestoreDone(restored, skipped, failed, vaultFileCount)
                )
                showToast(R.string.restore_done_title)
            }
        } catch (e: Exception) {
            if (e.isInterruptedFileJob()) {
                if (service.isTimedOut) {
                    postRestoreIfCurrent(
                        BackupStatus.RestoreFailed(
                            source, false, getString(R.string.file_job_timeout_message), restored,
                            skipped, failed, vaultFileCount
                        )
                    )
                    return
                }
                postRestoreIfCurrent(
                    BackupStatus.RestoreFailed(
                        source, false, getString(R.string.restore_error_cancelled), restored,
                        skipped, failed, vaultFileCount
                    )
                )
                return
            }
            e.printStackTrace()
            postRestoreIfCurrent(
                BackupStatus.RestoreFailed(
                    source,
                    e.isArchivePasswordError(),
                    getString(
                        when {
                            e.isArchivePasswordError() -> R.string.restore_error_wrong_password
                            e is UnsafeRestoreArchiveException || e is IllegalArgumentException ||
                                e is ArithmeticException -> R.string.restore_error_unsafe_archive
                            e is ChangedRestoreArchiveException ->
                                R.string.restore_error_changed_archive
                            e is ArchiveException && e.cause is IOException ->
                                R.string.restore_error_read_archive
                            e is ArchiveException || e is CorruptRestoreArchiveException ->
                                R.string.restore_error_corrupt_archive
                            else -> R.string.restore_error_write
                        }
                    ),
                    restored, skipped, failed, vaultFileCount
                )
            )
        }
    }

    @Throws(IOException::class)
    private fun restoreEntry(
        archive: ReadArchive,
        entry: ReadArchive.Entry,
        relativePath: String
    ) {
        val storageRoot = Environment.getExternalStorageDirectory()
        val destination = chooseRestoreDestination(relativePath, entry.size) {
            restoreDestinationState(storageRoot, it)
        }
        var sink: RestoreEntrySink? = null
        var entryFailed = false
        when (destination) {
            RestoreDestination.Skip -> ++skipped
            is RestoreDestination.Write -> {
                try {
                    sink = RestoreEntrySink.create(storageRoot, destination.relativePath)
                } catch (e: InterruptedIOException) {
                    throw e
                } catch (e: Exception) {
                    e.printStackTrace()
                    ++failed
                    entryFailed = true
                }
            }
        }
        try {
            val input = archive.newDataInputStream()
            val buffer = ByteArray(RESTORE_BUFFER_SIZE)
            var entrySize = 0L
            while (true) {
                throwIfInterrupted()
                val length = input.read(buffer)
                if (length < 0) {
                    break
                }
                entrySize = addRestoreSize(entrySize, length.toLong())
                if (sink != null) {
                    try {
                        sink.output.write(buffer, 0, length)
                    } catch (e: IOException) {
                        e.printStackTrace()
                        sink.abort()
                        sink = null
                        if (!entryFailed) {
                            ++failed
                            entryFailed = true
                        }
                    }
                }
                processedSize = addRestoreSize(processedSize, length.toLong())
                postProgressIfNeeded(relativePath.substringAfterLast('/'))
            }
            if (entrySize != entry.size) {
                throw CorruptRestoreArchiveException()
            }
            if (sink != null) {
                try {
                    sink.finish(entry.lastModifiedTime?.toMillis())
                    ++restored
                } catch (e: IOException) {
                    e.printStackTrace()
                    if (!entryFailed) {
                        ++failed
                    }
                }
            }
        } finally {
            sink?.abort()
        }
    }

    private fun postProgressIfNeeded(fileName: String) {
        val currentTimeMillis = System.currentTimeMillis()
        if (currentTimeMillis >= lastProgressMillis + NOTIFICATION_INTERVAL_MILLIS) {
            lastProgressMillis = currentTimeMillis
            val progress = if (expectedSize == 0L) {
                100
            } else {
                (processedSize.toDouble() * 100 / expectedSize).toInt().coerceIn(0, 100)
            }
            postProgress(progress, fileName)
        }
    }

    private fun postProgress(progress: Int, fileName: String?) {
        BackupStatusLiveData.postValue(BackupStatus.RestoreRunning(id, progress, fileName))
        postNotification(
            getString(R.string.restore_notification_title), fileName, null, null, 100, progress,
            false, true
        )
    }

    private fun postRestoreIfCurrent(status: BackupStatus) {
        val currentJobId = (BackupStatusLiveData.value as? BackupStatus.RestoreRunning)?.jobId
        if (currentJobId == null || screenStillShowsJob(currentJobId, id)) {
            BackupStatusLiveData.postValue(status)
        }
    }
}

private fun checkedRestoreEntryPath(entry: ReadArchive.Entry, isLegacyBackup: Boolean) =
    try {
        val name = if (entry.type == PosixFileType.DIRECTORY) {
            entry.name.removeSuffix("/")
        } else {
            entry.name
        }
        restoreEntryPath(name, isLegacyBackup)
    } catch (e: IllegalArgumentException) {
        throw UnsafeRestoreArchiveException(e)
    }

private data class RestoreArchiveInfo(
    val fileCount: Int,
    val size: Long,
    val vaultFileCount: Int,
    val needsPassword: Boolean
)

private class UnsafeRestoreArchiveException(cause: Throwable? = null) : IOException(cause)
private class CorruptRestoreArchiveException : IOException()
private class ChangedRestoreArchiveException : IOException()
private class EmptyRestoreArchiveException(val vaultFileCount: Int) : IOException()

private fun Exception.isArchivePasswordError(): Boolean =
    this is ArchiveException && (
        message == "Incorrect passphrase" || message == "Passphrase required for this entry"
    )

/**
 * Ordo's backups store each size after the entry's data (streamed ZIP), so a ZIP read as a stream reports size 0
 * and every entry looks cut short. Read with seeking: libarchive then takes the sizes from the central directory.
 */
@Throws(IOException::class)
private fun FileJob.openRestoreChannel(source: Uri): FileChannel {
    val descriptor = service.contentResolver.openFileDescriptor(source, "r")
        ?: throw IOException("Cannot open $source")
    return FileChannel::class.open(descriptor, "r")
}

@Throws(IOException::class)
private fun FileJob.readAndVerifyEntry(archive: ReadArchive, expectedSize: Long) {
    var size = 0L
    val input = archive.newDataInputStream()
    val buffer = ByteArray(RESTORE_BUFFER_SIZE)
    while (true) {
        throwIfInterrupted()
        val length = input.read(buffer)
        if (length < 0) {
            break
        }
        size = addRestoreSize(size, length.toLong())
    }
    if (size != expectedSize) {
        throw CorruptRestoreArchiveException()
    }
}

private fun restoreDestinationState(root: File, relativePath: String): RestoreDestinationState {
    val canonicalRoot = root.canonicalFile
    resolveRestoreFile(canonicalRoot, relativePath)
    // Inspect the lexical final component so even a dangling symlink counts as existing.
    val path = Paths.get(File(canonicalRoot, relativePath).path)
    return when {
        !Files.exists(path, LinkOption.NOFOLLOW_LINKS) -> RestoreDestinationState.Missing
        Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) ->
            RestoreDestinationState.ExistingFile(Files.size(path))
        else -> RestoreDestinationState.ExistingOther
    }
}

private class RestoreEntrySink private constructor(
    val output: FileOutputStream,
    private val temporary: File,
    private val target: File,
    private val storageRoot: File,
    private val relativePath: String
) {
    private var finished = false

    @Throws(IOException::class)
    fun finish(lastModifiedMillis: Long?) {
        output.flush()
        output.fd.sync()
        output.close()
        val verifiedTarget = resolveRestoreFile(storageRoot, relativePath)
        if (verifiedTarget != target || !isCanonicallyInsideStorage(temporary, storageRoot)) {
            throw IOException("Restore path changed while writing")
        }
        val targetPath = Paths.get(target.path)
        if (Files.exists(targetPath, LinkOption.NOFOLLOW_LINKS)) {
            throw FileAlreadyExistsException(target.path)
        }
        Files.move(Paths.get(temporary.path), targetPath)
        finished = true
        if (lastModifiedMillis != null) {
            target.setLastModified(lastModifiedMillis)
        }
    }

    fun abort() {
        if (finished) {
            return
        }
        try {
            output.close()
        } catch (e: IOException) {
            e.printStackTrace()
        }
        // This is an Ordo-created partial file, never an existing user file.
        if (!temporary.delete() && temporary.exists()) {
            IOException("Could not remove partial restore file $temporary").printStackTrace()
        }
    }

    companion object {
        @Throws(IOException::class)
        fun create(storageRoot: File, relativePath: String): RestoreEntrySink {
            var target = resolveRestoreFile(storageRoot, relativePath)
            val parent = target.parentFile ?: throw IOException("Missing parent for $target")
            if (!parent.isDirectory && !parent.mkdirs()) {
                throw IOException("Cannot create $parent")
            }
            // Existing symlinks in the parent chain are resolved only now that all parents exist.
            target = resolveRestoreFile(storageRoot, relativePath)
            if (restoreDestinationState(storageRoot, relativePath) !is
                RestoreDestinationState.Missing) {
                throw FileAlreadyExistsException(target.path)
            }
            val temporary = File.createTempFile(".ordo-restore-", ".part", target.parentFile)
            if (!isCanonicallyInsideStorage(temporary, storageRoot)) {
                temporary.delete()
                throw IOException("Temporary file left shared storage")
            }
            return try {
                RestoreEntrySink(
                    FileOutputStream(temporary), temporary, target, storageRoot, relativePath
                )
            } catch (e: IOException) {
                temporary.delete()
                throw e
            }
        }
    }
}

internal fun isCanonicallyInsideStorage(file: File, storageRoot: File): Boolean {
    val canonicalRoot = storageRoot.canonicalFile
    return file.canonicalFile.path.startsWith("${canonicalRoot.path}${File.separator}")
}

internal fun incrementRestoreCount(count: Int): Int {
    if (count == Int.MAX_VALUE) {
        throw ArithmeticException("Too many files in backup")
    }
    return count + 1
}

internal fun addRestoreSize(size: Long, addedSize: Long): Long {
    if (addedSize < 0 || size > Long.MAX_VALUE - addedSize) {
        throw ArithmeticException("Backup size is too large")
    }
    return size + addedSize
}

private const val RESTORE_BUFFER_SIZE = 64 * 1024

/**
 * Ordo: writes the chosen folders and the vault into one ZIP at [target], a document the user
 * picked on a USB drive or in a cloud app. Files that cannot be opened are skipped and reported
 * instead of failing the whole backup; a file that fails while it is read stops the backup.
 */
class BackupJob(
    private val folders: List<Path>,
    private val includeVault: Boolean,
    private val target: Uri,
    private val password: String?
) : FileJob() {
    private val skipped = mutableListOf<String>()
    private var isTargetCut = false

    @Throws(IOException::class)
    override fun run() {
        var writtenSize = 0L
        // Counts toward the progress only: these files are not in the ZIP, so not in the size it reports.
        var skippedSize = 0L
        try {
            postProgress(-1, null)
            val sources = collectSources()
            if (sources.isEmpty()) {
                throwIfInterrupted()
                deleteTarget()
                postIfCurrent(BackupStatus.Failed(null, false))
                return
            }
            val totalSize = sources.sumOf { it.size }.coerceAtLeast(1)
            var fileCount = 0
            var lastProgressMillis = 0L
            // The system picker can hand out an older backup: it is cut only once the new one
            // surely fits. Providers without "rw", like cloud apps, cut it at once, as before.
            val existingPfd = try {
                service.contentResolver.openFileDescriptor(target, "rw")
            } catch (e: Exception) {
                null
            }
            val existingDataSize = existingPfd?.let {
                try {
                    Os.fstat(it.fileDescriptor).st_size
                } catch (e: ErrnoException) {
                    UNKNOWN_SIZE
                }
            } ?: documentSize()
            // An unknown size must not count as empty: the old backup would be cut.
            if (existingDataSize != 0L) {
                existingPfd?.close()
                throwIfInterrupted()
                postIfCurrent(
                    BackupStatus.Failed(null, false, getString(R.string.backup_failed_name_taken))
                )
                return
            }
            val mode = if (existingPfd != null) "rw" else "wt"
            val pfd = existingPfd ?: service.contentResolver.openFileDescriptor(target, "wt")
                ?: throw IOException("Cannot open $target")
            isTargetCut = existingPfd == null
            if (isTargetCut) {
                markBackupUnfinished(target)
            }
            val fileDescriptor = pfd.fileDescriptor
            val channel = FileChannel::class.open(pfd, mode)
            channel.use {
                val existingSize = if (isTargetCut) 0L else Os.fstat(fileDescriptor).st_size
                // Minutes of copying should not end with a full drive. Cloud providers hand out a
                // pipe, which reports no blocks.
                val stat = Os.fstatvfs(fileDescriptor)
                val freeSize = stat.f_bavail * stat.f_frsize + existingSize
                if (stat.f_blocks > 0 && freeSize < totalSize) {
                    throwIfInterrupted()
                    deleteTarget()
                    postIfCurrent(
                        BackupStatus.Failed(
                            null, false,
                            getString(
                                R.string.backup_failed_space_format,
                                totalSize.asFileSize().formatHumanReadable(service),
                                freeSize.asFileSize().formatHumanReadable(service)
                            )
                        )
                    )
                    return
                }
                if (!isTargetCut) {
                    try {
                        Os.ftruncate(fileDescriptor, 0)
                    } catch (e: ErrnoException) {
                        throw IOException(e)
                    }
                    isTargetCut = true
                    markBackupUnfinished(target)
                }
                ArchiveWriter(channel, Archive.FORMAT_ZIP, Archive.FILTER_NONE, password).use {
                    writer ->
                    // Comes first, so the restore knows how vault files are named before it reads one.
                    writer.writeDirectory(
                        BACKUP_VAULT_FOLDER, FileTime.fromMillis(System.currentTimeMillis())
                    )
                    for (source in sources) {
                        throwIfInterrupted()
                        val inputStream = try {
                            source.open()
                        } catch (e: InterruptedIOException) {
                            throw e
                        } catch (e: IOException) {
                            e.printStackTrace()
                            skipped += source.name
                            skippedSize += source.size
                            continue
                        }
                        // A read error here stops the backup: the entry is started and cannot be taken back.
                        BackupSourceStream(inputStream, source.size, source.name).use {
                            writer.write(
                                it, source.name, source.size, source.lastModifiedTime,
                                PROGRESS_INTERVAL_MILLIS
                            ) { size ->
                                writtenSize += size
                                val currentTimeMillis = System.currentTimeMillis()
                                if (currentTimeMillis >=
                                    lastProgressMillis + NOTIFICATION_INTERVAL_MILLIS) {
                                    lastProgressMillis = currentTimeMillis
                                    postProgress(
                                        ((writtenSize + skippedSize) * 100 / totalSize).toInt().coerceAtMost(100),
                                        source.name.substringAfterLast('/')
                                    )
                                }
                            }
                        }
                        ++fileCount
                    }
                }
                // People unplug the drive right after "done", so the data must be on it by then.
                // A full drive also only shows up here: writes land in the cache first, and
                // closing a ParcelFileDescriptor swallows errors.
                try {
                    Os.fsync(fileDescriptor)
                } catch (e: ErrnoException) {
                    // EINVAL is a pipe of a cloud provider, which cannot be synced.
                    if (e.errno != OsConstants.EINVAL) {
                        throw IOException(e)
                    }
                }
            }
            markBackupFinished(target)
            throwIfInterrupted()
            if (postIfCurrent(BackupStatus.Done(fileCount, writtenSize, skipped.toList()))) {
                showToast(R.string.backup_done_toast)
            }
        } catch (e: Exception) {
            // A blocked write that gets cancelled fails with the interrupt flag still set.
            val isCancelled = e is InterruptedIOException || Thread.interrupted()
            deleteTarget()
            if (isCancelled && service.isTimedOut) {
                postIfCurrent(
                    BackupStatus.Failed(null, false, getString(R.string.file_job_timeout_message))
                )
                return
            }
            if (isCancelled) {
                // Also replaces a progress update of this job that is still on its way.
                val runningJobId = (BackupStatusLiveData.value as? BackupStatus.Running)?.jobId
                if (runningJobId == null || screenStillShowsJob(runningJobId, id)) {
                    BackupStatusLiveData.postValue(BackupStatus.Idle)
                }
                return
            }
            e.printStackTrace()
            postIfCurrent(
                BackupStatus.Failed(
                    e.toString(), writtenSize >= FAT32_FILE_SIZE_HINT,
                    (e as? BackupSourceException)?.let {
                        getString(R.string.backup_failed_read_format, it.fileName)
                    }
                )
            )
        }
    }

    @Throws(IOException::class)
    private fun collectSources(): List<BackupSource> {
        val storageRoot = Environment.getExternalStorageDirectory().path
        val usedNames = mutableSetOf<String>()
        val sources = mutableListOf<BackupSource>()
        // The target may lie in a folder that is backed up (A15: the ZIP held an entry for itself).
        val targetPaths = targetPaths(storageRoot)
        val targetNames = targetPaths.map { it.substringAfterLast('/') }.toSet()
        fun isTarget(file: Path): Boolean {
            val path = file.toString()
            if (path in targetPaths) return true
            // Spelled another way (a symlink such as /sdcard on the way): only same-named files are resolved.
            if (path.substringAfterLast('/') !in targetNames) return false
            return try {
                File(path).canonicalPath in targetPaths
            } catch (e: IOException) {
                false
            }
        }
        for (folder in withoutNestedFolders(folders.map { it.toString() })) {
            Files.walkFileTree(Paths.get(folder), object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(
                    directory: Path,
                    attributes: BasicFileAttributes
                ): FileVisitResult =
                    // App data the restore must not write back; on Android 6 to 10 it is readable.
                    if (isProtectedAndroidPath(backupEntryName(directory.toString(), storageRoot))) {
                        FileVisitResult.SKIP_SUBTREE
                    } else {
                        FileVisitResult.CONTINUE
                    }

                override fun visitFile(
                    file: Path,
                    attributes: BasicFileAttributes
                ): FileVisitResult {
                    throwIfInterrupted()
                    if (attributes.isRegularFile && !isTarget(file)) {
                        val entryName = backupEntryName(file.toString(), storageRoot)
                        // One entry the restore refuses would make the whole backup unrestorable.
                        if (!isRestorableBackupEntry(entryName)) {
                            skipped += entryName
                            return FileVisitResult.CONTINUE
                        }
                        val name = uniqueEntryName(entryName, usedNames)
                        sources += BackupSource(
                            name, attributes.size(), attributes.lastModifiedTime()
                        ) { file.newInputStream() }
                    }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, exception: IOException): FileVisitResult {
                    if (exception is InterruptedIOException) {
                        throw exception
                    }
                    exception.printStackTrace()
                    skipped += backupEntryName(file.toString(), storageRoot)
                    return FileVisitResult.CONTINUE
                }
            })
        }
        if (includeVault) {
            for (entry in Vault.store.entries()) {
                val entryName =
                    "$BACKUP_VAULT_FOLDER/${backupEntryName(entry.originalPath, storageRoot)}"
                if (!isRestorableBackupEntry(entryName, isVault = true)) {
                    skipped += entryName
                    continue
                }
                val name = uniqueEntryName(entryName, usedNames)
                sources += BackupSource(name, entry.size, FileTime.fromMillis(entry.addedAt)) {
                    Vault.store.open(entry)
                }
            }
        }
        return sources
    }

    /** Where the target document lies, canonical too (backupTargetPaths), or nothing for a cloud provider. */
    private fun targetPaths(storageRoot: String): Set<String> {
        val documentId = try {
            DocumentsContract.getDocumentId(target)
        } catch (e: Exception) {
            null
        }
        val fdPath = try {
            service.contentResolver.openFileDescriptor(target, "r")?.use { Os.readlink("/proc/self/fd/${it.fd}") }
        } catch (e: Exception) {
            null
        }
        val paths = backupTargetPaths(target.authority, documentId, fdPath, storageRoot)
        return paths + paths.mapNotNull {
            try {
                File(it).canonicalPath
            } catch (e: IOException) {
                null
            }
        }
    }

    private fun postProgress(progress: Int, fileName: String?) {
        BackupStatusLiveData.postValue(BackupStatus.Running(id, progress, fileName))
        postNotification(
            getString(R.string.backup_notification_title), fileName, null, null, 100,
            progress.coerceAtLeast(0), progress < 0, true
        )
    }

    private fun postIfCurrent(status: BackupStatus): Boolean {
        val runningJobId = (BackupStatusLiveData.value as? BackupStatus.Running)?.jobId
        if (!screenStillShowsJob(runningJobId, id)) {
            return false
        }
        BackupStatusLiveData.postValue(status)
        return true
    }

    private fun documentSize(): Long =
        try {
            service.contentResolver.query(
                target, arrayOf(OpenableColumns.SIZE), null, null, null
            )?.use {
                if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else UNKNOWN_SIZE
            } ?: UNKNOWN_SIZE
        } catch (e: Exception) {
            UNKNOWN_SIZE
        }

    // A half-written backup looks like a real one, so it must not stay on the drive. A file the
    // picker handed out that still holds data, such as an older backup, is not ours to delete.
    private fun deleteTarget() {
        if (!isTargetCut) {
            deleteDocumentIfEmpty(target)
            return
        }
        try {
            DocumentsContract.deleteDocument(service.contentResolver, target)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        markBackupFinished(target)
    }

    private class BackupSource(
        val name: String,
        val size: Long,
        val lastModifiedTime: FileTime,
        val open: () -> InputStream
    )

    companion object {
        // FAT32 drives cannot hold a file of 4 GB or more.
        private const val FAT32_FILE_SIZE_HINT = 3_900_000_000L
        private const val UNKNOWN_SIZE = -1L
    }
}
