/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import android.net.Uri
import android.os.Environment
import android.os.Looper
import android.provider.DocumentsContract
import android.system.Os
import android.system.OsConstants
import android.system.StructStat
import android.system.StructStatVfs
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.backup.BACKUP_VAULT_FOLDER
import me.zhanghai.android.files.backup.BackupStatus
import me.zhanghai.android.files.backup.BackupStatusLiveData
import me.zhanghai.android.files.backup.deleteUnfinishedBackup
import me.zhanghai.android.files.compat.NioUtilsCompat
import me.zhanghai.android.files.vault.Vault
import me.zhanghai.android.files.vault.clearVault
import me.zhanghai.android.libarchive.Archive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * Archive, backup and restore with the archive library replaced by java.util.zip (see [ShadowZipReadArchive]):
 * which files go in, which come back out, and what the backup screen is told on the way.
 */
@Config(
    shadows = [ShadowZipReadArchive::class, ShadowZipArchiveWriter::class],
    instrumentedPackages = [ARCHIVER_PACKAGE]
)
class ArchiveBackupRestoreTest : FileJobTestBase() {
    private lateinit var storage: File

    /** What the backup target's file system reports: size of the picked file, and free space. */
    private var targetSize = 0L
    private var freeBlocks = 1_000_000L

    @Before
    fun setUp() {
        mockkStatic(Paths::class)
        every { Paths.get(any<String>(), *anyVararg<String>()) } answers { fs.getPath(firstArg()) }
        // A descriptor from the content resolver becomes a JVM channel; libcore's own needs Android's runtime.
        mockkObject(NioUtilsCompat)
        every { NioUtilsCompat.newFileChannel(any(), any(), any()) } answers {
            val fd = secondArg<FileDescriptor>()
            if (thirdArg<Int>() and OsConstants.O_ACCMODE == OsConstants.O_RDONLY) {
                FileInputStream(fd).channel
            } else {
                FileOutputStream(fd).channel
            }
        }
        mockkStatic(Os::class)
        every { Os.fstat(any()) } answers { StructStat(0, 0, 0, 1, 0, 0, 0, targetSize, 0, 0, 0, 4096, 0) }
        every { Os.fstatvfs(any()) } answers {
            StructStatVfs(4096, 4096, 2_000_000, freeBlocks, freeBlocks, 0, 0, 0, 0, 0, 255)
        }
        every { Os.ftruncate(any(), any()) } just Runs
        every { Os.fsync(any()) } just Runs
        every { Os.readlink(any()) } answers { File(folder.root, "backup.zip").path }
        @Suppress("DEPRECATION")
        storage = Environment.getExternalStorageDirectory().apply { mkdirs() }
        BackupStatusLiveData.value = BackupStatus.Idle
        clearVault()
    }

    @After
    fun tearDown() {
        unmockkStatic(Paths::class)
        unmockkStatic(Os::class)
        unmockkObject(NioUtilsCompat)
        BackupStatusLiveData.value = BackupStatus.Idle
        storage.listFiles()?.forEach { it.deleteRecursively() }
        clearVault()
    }

    private fun status(): BackupStatus {
        shadowOf(Looper.getMainLooper()).idle()
        return BackupStatusLiveData.value!!
    }

    // Archive (compress)

    @Test
    fun archivePutsEachSourceUnderItsOwnName() {
        val album = dir("album")
        file("a.txt", "a", album)
        file("sub/b.txt", "b", album)
        val single = file("c.txt", "c")
        val archive = File(folder.root, "out.zip")

        ArchiveFileJob(
            listOf(album.path(), single.path()), archive.path(), Archive.FORMAT_ZIP, Archive.FILTER_NONE, null
        ).runJobOk()

        assertEquals(
            mapOf("album/" to "/", "album/a.txt" to "a", "album/sub/" to "/", "album/sub/b.txt" to "b", "c.txt" to "c"),
            unzip(archive)
        )
    }

    @Test
    fun archiveNeverOverwritesAnExistingFile() {
        val archive = file("out.zip", "precious")

        assertTrue(
            ArchiveFileJob(
                listOf(file("a.txt").path()), archive.path(), Archive.FORMAT_ZIP, Archive.FILTER_NONE, null
            ).runJob() != null
        )

        assertEquals("precious", archive.readText())
    }

    @Test
    fun archiveOfASourceThatCannotBeReadLeavesNoHalfArchive() {
        val locked = file("a.txt").apply {
            setReadable(false)
            assumeLocked(canRead())
        }
        val archive = File(folder.root, "out.zip")
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        ArchiveFileJob(
            listOf(locked.path()), archive.path(), Archive.FORMAT_ZIP, Archive.FILTER_NONE, null
        ).runJobOk(prompts)

        assertEquals(listOf(string(R.string.file_job_archive_error_title_format, "a.txt")), prompts.errors)
        assertFalse(archive.exists())
    }

    // Backup

    private val target: File
        get() = File(folder.root, "backup.zip")

    /** The file the system picker created for the backup: there and empty. */
    private fun pickedTarget(): Uri = Uri.fromFile(target.apply { writeBytes(ByteArray(0)) })

    private fun runBackup(vararg folders: File, includeVault: Boolean = false): BackupJob {
        val job = BackupJob(folders.map { it.path() }, includeVault, pickedTarget(), null)
        BackupStatusLiveData.value = BackupStatus.Running(job.id, -1, null)
        job.runJobOk()
        return job
    }

    @Test
    fun backupWritesTheMarkerThenEveryFileByItsPathInStorage() {
        file("DCIM/a.jpg", "a", storage)
        file("DCIM/Camera/b.jpg", "b", storage)
        file("Docs/c.txt", "c", storage)

        runBackup(File(storage, "DCIM"), File(storage, "Docs"), File(storage, "DCIM/Camera"))

        val done = status() as BackupStatus.Done
        assertEquals(3, done.fileCount)
        assertEquals(3L, done.size)
        assertEquals(emptyList<String>(), done.skipped)
        assertEquals(
            mapOf("$BACKUP_VAULT_FOLDER/" to "/", "DCIM/a.jpg" to "a", "DCIM/Camera/b.jpg" to "b", "Docs/c.txt" to "c"),
            unzip(target)
        )
        assertEquals(string(R.string.backup_done_toast), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun backupLeavesOutAppDataAndReportsWhatItCouldNotRead() {
        file("Android/data/app/x.txt", "x", storage)
        file("DCIM/a.jpg", "a", storage)
        file("DCIM/bad\\name.jpg", "b", storage)
        file("DCIM/locked.jpg", "l", storage).apply {
            setReadable(false)
            assumeLocked(canRead())
        }

        runBackup(storage)

        val done = status() as BackupStatus.Done
        assertEquals(1, done.fileCount)
        // Only what is in the ZIP: the locked file is not.
        assertEquals(1L, done.size)
        assertEquals(setOf("DCIM/bad\\name.jpg", "DCIM/locked.jpg"), done.skipped.toSet())
        assertEquals(mapOf("$BACKUP_VAULT_FOLDER/" to "/", "DCIM/a.jpg" to "a"), unzip(target))
    }

    @Test(timeout = 60_000)
    fun finishedBackupIsNotDeletedAtTheNextStart() {
        mockkStatic(DocumentsContract::class)
        try {
            every { DocumentsContract.deleteDocument(any(), any()) } answers { File(secondArg<Uri>().path!!).delete() }
            file("DCIM/a.jpg", "a", storage)

            runBackup(File(storage, "DCIM"))

            assertTrue(status() is BackupStatus.Done)
            // Even a file that no longer looks like a whole ZIP: the backup left no record of it.
            target.writeText("changed later")
            deleteUnfinishedBackup()
            assertEquals("changed later", target.readText())
        } finally {
            unmockkStatic(DocumentsContract::class)
        }
    }

    @Test
    fun backupIncludesTheVaultUnderItsOwnFolder() {
        file("DCIM/a.jpg", "a", storage)
        Vault.store.add(File(storage, "DCIM/secret.jpg").path, "s".byteInputStream())

        runBackup(File(storage, "DCIM"), includeVault = true)

        assertEquals(
            mapOf(
                "$BACKUP_VAULT_FOLDER/" to "/", "DCIM/a.jpg" to "a", "$BACKUP_VAULT_FOLDER/DCIM/secret.jpg" to "s"
            ),
            unzip(target)
        )
    }

    @Test
    fun backupSavedIntoABackedUpFolderLeavesItselfOut() {
        file("DCIM/a.jpg", "a", storage)
        val inside = File(storage, "DCIM/backup.zip").apply { writeBytes(ByteArray(0)) }
        every { Os.readlink(any()) } returns inside.path
        val job = BackupJob(listOf(File(storage, "DCIM").path()), false, Uri.fromFile(inside), null)
        BackupStatusLiveData.value = BackupStatus.Running(job.id, -1, null)

        job.runJobOk()

        assertEquals(mapOf("$BACKUP_VAULT_FOLDER/" to "/", "DCIM/a.jpg" to "a"), unzip(inside))
    }

    @Test
    fun backupThatDoesNotFitFailsBeforeTouchingTheTarget() {
        file("DCIM/a.jpg", "a".repeat(10_000), storage)
        freeBlocks = 1

        runBackup(File(storage, "DCIM"))

        val failed = status() as BackupStatus.Failed
        assertNull(failed.detail)
        assertTrue(failed.message!!.isNotEmpty())
        assertEquals(0L, target.length())
    }

    @Test
    fun pickedFileThatHoldsDataIsNotOverwritten() {
        file("DCIM/a.jpg", "a", storage)
        targetSize = 100

        runBackup(File(storage, "DCIM"))

        assertEquals(string(R.string.backup_failed_name_taken), (status() as BackupStatus.Failed).message)
        assertEquals(0L, target.length())
    }

    // Restore check

    private fun backupFile(bytes: ByteArray): Uri = Uri.fromFile(File(folder.root, "b.zip").apply { writeBytes(bytes) })

    private fun ordoBackup(vararg entries: Pair<String, String?>, comments: Map<String, String> = emptyMap()) =
        backupFile(zipBytes("$BACKUP_VAULT_FOLDER/" to null, *entries, comments = comments))

    private fun check(source: Uri, password: String? = null): BackupStatus {
        val job = RestorePreviewJob(source, password)
        BackupStatusLiveData.value = BackupStatus.RestoreChecking(job.id, source)
        job.runJobOk()
        return status()
    }

    private fun checkFails(source: Uri, password: String? = null): String =
        (check(source, password) as BackupStatus.RestoreFailed).message

    @Test
    fun checkCountsTheFilesAndTheVaultFilesThatStayOut() {
        val source = ordoBackup(
            "DCIM/" to null, "DCIM/a.jpg" to "aaa", "Docs/b.txt" to "bb", "$BACKUP_VAULT_FOLDER/DCIM/s.jpg" to "s"
        )

        val preview = check(source) as BackupStatus.RestorePreview

        assertEquals(listOf(2, 1), listOf(preview.fileCount, preview.vaultFileCount))
        assertEquals(5L, preview.size)
    }

    @Test
    fun olderBackupsNamedTheVaultFolderInTheAppLanguage() {
        val source = backupFile(zipBytes("Tresor/s.jpg" to "s", "DCIM/a.jpg" to "a"))

        val preview = check(source) as BackupStatus.RestorePreview

        assertEquals(listOf(1, 1), listOf(preview.fileCount, preview.vaultFileCount))
    }

    @Test
    fun checkRefusesWhatCannotBeRestoredSafely() {
        val unsafe = string(R.string.restore_error_unsafe_archive)
        assertEquals(unsafe, checkFails(ordoBackup("../escape.txt" to "x")))
        assertEquals(unsafe, checkFails(ordoBackup("Android/data/app/x" to "x")))
        assertEquals(unsafe, checkFails(ordoBackup("link" to "x", comments = mapOf("link" to "symlink"))))
    }

    @Test
    fun checkTellsEmptyVaultOnlyAndBrokenBackupsApart() {
        assertEquals(string(R.string.restore_error_empty), checkFails(ordoBackup()))
        assertEquals(
            string(R.string.restore_error_vault_only), checkFails(ordoBackup("$BACKUP_VAULT_FOLDER/s.jpg" to "s"))
        )
        assertEquals(string(R.string.restore_error_corrupt_archive), checkFails(backupFile("not a zip".toByteArray())))
        assertEquals(
            string(R.string.restore_error_corrupt_archive),
            checkFails(ordoBackup("a.txt" to "a", comments = mapOf("a.txt" to "size=99")))
        )
    }

    @Test
    fun encryptedBackupAsksForThePasswordAndChecksIt() {
        val source = ordoBackup("a.txt" to "a", comments = mapOf("a.txt" to "encrypted"))

        assertTrue(check(source) is BackupStatus.RestoreNeedsPassword)

        val wrong = check(source, "wrong") as BackupStatus.RestoreFailed
        assertTrue(wrong.passwordRequired)
        assertEquals(string(R.string.restore_error_wrong_password), wrong.message)

        assertEquals(1, (check(source, ShadowZipReadArchive.PASSWORD) as BackupStatus.RestorePreview).fileCount)
    }

    // Restore

    private fun restore(source: Uri, fileCount: Int, size: Long, vaultFileCount: Int = 0): BackupStatus {
        val job = RestoreBackupJob(source, null, fileCount, size, vaultFileCount)
        BackupStatusLiveData.value = BackupStatus.RestoreRunning(job.id, 0, null)
        job.runJobOk()
        return status()
    }

    @Test
    fun restoreWritesEveryFileAndLeavesTheVaultFilesOut() {
        val source = ordoBackup("DCIM/a.jpg" to "aaa", "Docs/b.txt" to "bb", "$BACKUP_VAULT_FOLDER/DCIM/s.jpg" to "s")

        val done = restore(source, 2, 5, 1) as BackupStatus.RestoreDone

        assertEquals(listOf(2, 0, 0, 1), listOf(done.restored, done.skipped, done.failed, done.vaultSkipped))
        assertEquals("aaa", File(storage, "DCIM/a.jpg").readText())
        assertEquals("bb", File(storage, "Docs/b.txt").readText())
        assertFalse(File(storage, "DCIM/s.jpg").exists())
        assertEquals(string(R.string.restore_done_title), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun restoreSkipsTheSameFileAndKeepsADifferentOneNextToIt() {
        file("DCIM/a.jpg", "aaa", storage)
        file("Docs/b.txt", "mine", storage)

        val done = restore(ordoBackup("DCIM/a.jpg" to "aaa", "Docs/b.txt" to "bb"), 2, 5) as BackupStatus.RestoreDone

        assertEquals(listOf(1, 1, 0), listOf(done.restored, done.skipped, done.failed))
        assertEquals("mine", File(storage, "Docs/b.txt").readText())
        assertEquals("bb", File(storage, "Docs/b (restored).txt").readText())
    }

    @Test
    fun fileThatCannotBeWrittenCountsAsFailedAndTheRestGoesOn() {
        // "Docs" is a file, so nothing can go into the folder of that name.
        file("Docs", "a file", storage)

        val done = restore(ordoBackup("Docs/b.txt" to "bb", "DCIM/a.jpg" to "a"), 2, 3) as BackupStatus.RestoreDone

        assertEquals(listOf(1, 0, 1), listOf(done.restored, done.skipped, done.failed))
        assertEquals("a", File(storage, "DCIM/a.jpg").readText())
        assertEquals(listOf("DCIM", "Docs"), storage.list()!!.sorted())
    }

    @Test
    fun backupThatChangedSinceTheCheckIsNotTrusted() {
        val source = ordoBackup("DCIM/a.jpg" to "aaa", "Docs/b.txt" to "bb")

        val fewer = restore(source, 1, 3) as BackupStatus.RestoreFailed
        assertEquals(string(R.string.restore_error_changed_archive), fewer.message)
        val otherSize = restore(source, 2, 6) as BackupStatus.RestoreFailed
        assertEquals(string(R.string.restore_error_changed_archive), otherSize.message)
    }

    @Test
    fun restoreOfAnUnsafeEntryStopsWithoutWritingIt() {
        val failed = restore(ordoBackup("../escape.txt" to "x"), 1, 1) as BackupStatus.RestoreFailed

        assertEquals(string(R.string.restore_error_unsafe_archive), failed.message)
        assertFalse(File(storage.parentFile, "escape.txt").exists())
    }

    @Test
    fun restoreOfAnEntryShorterThanAnnouncedIsCorrupt() {
        val source = ordoBackup("a.txt" to "a", comments = mapOf("a.txt" to "size=99"))

        val failed = restore(source, 1, 99) as BackupStatus.RestoreFailed

        assertEquals(string(R.string.restore_error_corrupt_archive), failed.message)
        assertFalse(File(storage, "a.txt").exists())
        assertEquals(emptyList<String>(), storage.list()!!.toList())
    }
}
