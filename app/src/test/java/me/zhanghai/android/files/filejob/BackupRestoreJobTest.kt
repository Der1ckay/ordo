/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import android.net.Uri
import android.os.Environment
import android.os.Looper
import android.provider.DocumentsContract
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.backup.BackupStatus
import me.zhanghai.android.files.backup.BackupStatusLiveData
import me.zhanghai.android.files.backup.deleteUnfinishedBackup
import me.zhanghai.android.files.backup.markBackupFinished
import me.zhanghai.android.files.backup.markBackupUnfinished
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * What backup, restore check and restore report to the backup screen when they stop before the archive is written
 * or read: nothing to back up, a backup file that cannot be opened, cancel and the time limit, and a screen that
 * moved on.
 */
class BackupRestoreJobTest : FileJobTestBase() {
    private lateinit var storage: File

    @Before
    fun setUp() {
        mockkStatic(Paths::class)
        every { Paths.get(any<String>(), *anyVararg<String>()) } answers { fs.getPath(firstArg()) }
        @Suppress("DEPRECATION")
        storage = Environment.getExternalStorageDirectory().apply { mkdirs() }
        BackupStatusLiveData.value = BackupStatus.Idle
    }

    @After
    fun tearDown() {
        unmockkStatic(Paths::class)
        BackupStatusLiveData.value = BackupStatus.Idle
        storage.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun status(): BackupStatus {
        shadowOf(Looper.getMainLooper()).idle()
        return BackupStatusLiveData.value!!
    }

    private fun missingUri(name: String): Uri = Uri.fromFile(File(folder.root, name))

    /** Runs [job] the way FileJobService.backup() starts it: the screen already shows this job. */
    private fun BackupJob.runShown() {
        BackupStatusLiveData.value = BackupStatus.Running(id, -1, null)
        runJobOk()
    }

    private fun backup(vararg folders: File, target: Uri = missingUri("backup.zip")): BackupJob =
        BackupJob(folders.map { it.path() }, includeVault = false, target = target, password = null)

    @Test(timeout = 60_000)
    fun startAfterAKillDeletesOnlyTheRecordedHalfBackup() {
        mockkStatic(DocumentsContract::class)
        try {
            every { DocumentsContract.deleteDocument(any(), any()) } answers { File(secondArg<Uri>().path!!).delete() }
            val half = file("half.zip", "PK\u0003\u0004 cut off")
            val complete = File(folder.root, "complete.zip").apply {
                ZipOutputStream(outputStream()).use { it.putNextEntry(ZipEntry("a.txt")); it.write(1) }
            }
            val other = file("other.zip", "not recorded")

            markBackupUnfinished(Uri.fromFile(half))
            deleteUnfinishedBackup()
            assertFalse(half.exists())

            // A kill right after the backup was closed: the record is still there, the ZIP is whole.
            markBackupUnfinished(Uri.fromFile(complete))
            deleteUnfinishedBackup()
            assertTrue(complete.exists())

            // A finished backup leaves no record behind.
            markBackupUnfinished(Uri.fromFile(other))
            markBackupFinished(Uri.fromFile(other))
            deleteUnfinishedBackup()
            assertTrue(other.exists())
        } finally {
            unmockkStatic(DocumentsContract::class)
        }
    }

    @Test
    fun nothingToBackUpFailsWithoutDetail() {
        val empty = File(storage, "Empty").apply { mkdirs() }

        backup(empty).runShown()

        val failed = status() as BackupStatus.Failed
        assertNull(failed.detail)
        assertNull(failed.message)
        assertEquals(false, failed.isLarge)
    }

    @Test
    fun appDataAndNamesTheRestoreRefusesAreNeverBackedUp() {
        // Only files a restore would refuse: app data and a name with a backslash.
        file("Android/data/app/a.txt", parent = storage)
        file("Docs/bad\\name.txt", parent = storage)

        backup(storage).runShown()

        assertNull((status() as BackupStatus.Failed).detail)
    }

    @Test
    fun cancelledBackupReturnsTheScreenToIdle() {
        file("DCIM/a.jpg", parent = storage)
        val job = backup(File(storage, "DCIM"))
        BackupStatusLiveData.value = BackupStatus.Running(job.id, -1, null)

        Thread.currentThread().interrupt()
        job.runJobOk()

        assertTrue(status() is BackupStatus.Idle)
    }

    @Test
    fun backupStoppedByTheTimeLimitSaysSo() {
        file("DCIM/a.jpg", parent = storage)
        controller.get().onTimeout(0, 0)
        val job = backup(File(storage, "DCIM"))
        BackupStatusLiveData.value = BackupStatus.Running(job.id, -1, null)

        Thread.currentThread().interrupt()
        job.runJobOk()

        assertEquals(string(R.string.file_job_timeout_message), (status() as BackupStatus.Failed).message)
    }

    @Test
    fun backupWhoseScreenMovedOnPostsNothing() {
        val job = backup(File(storage, "Empty").apply { mkdirs() })
        BackupStatusLiveData.value = BackupStatus.Running(job.id + 1, -1, null)

        job.runJobOk()

        // Its progress may still arrive (the screen ignores a job it no longer shows), its result does not.
        assertFalse(status() is BackupStatus.Failed)
    }

    @Test
    fun checkOfABackupThatCannotBeOpenedFailsWithAReadError() {
        val source = missingUri("gone.zip")
        val job = RestorePreviewJob(source, null)
        BackupStatusLiveData.value = BackupStatus.RestoreChecking(job.id, source)

        job.runJobOk()

        val failed = status() as BackupStatus.RestoreFailed
        assertEquals(source, failed.source)
        assertEquals(false, failed.passwordRequired)
        assertEquals(string(R.string.restore_error_read_archive), failed.message)
    }

    @Test
    fun checkWhoseScreenMovedOnPostsNothing() {
        val source = missingUri("gone.zip")
        val job = RestorePreviewJob(source, null)
        BackupStatusLiveData.value = BackupStatus.RestoreChecking(job.id + 1, source)

        job.runJobOk()

        assertEquals(job.id + 1, (status() as BackupStatus.RestoreChecking).jobId)
    }

    @Test
    fun cancelledCheckReturnsTheScreenToIdle() {
        val source = missingUri("gone.zip")
        val job = RestorePreviewJob(source, null)
        BackupStatusLiveData.value = BackupStatus.RestoreChecking(job.id, source)

        Thread.currentThread().interrupt()
        job.runJobOk()

        assertTrue(status() is BackupStatus.Idle)
    }

    private fun restore(source: Uri) = RestoreBackupJob(source, null, 1, 1, 0)

    @Test
    fun restoreOfABackupThatCannotBeOpenedFailsAndRestoresNothing() {
        val source = missingUri("gone.zip")

        restore(source).runJobOk()

        val failed = status() as BackupStatus.RestoreFailed
        assertEquals(source, failed.source)
        assertEquals(string(R.string.restore_error_write), failed.message)
        assertEquals(listOf(0, 0, 0), listOf(failed.restored, failed.skipped, failed.failed))
    }

    @Test
    fun cancelledRestoreSaysItWasCancelled() {
        Thread.currentThread().interrupt()
        restore(missingUri("gone.zip")).runJobOk()

        assertEquals(string(R.string.restore_error_cancelled), (status() as BackupStatus.RestoreFailed).message)
    }

    @Test
    fun restoreStoppedByTheTimeLimitSaysSo() {
        controller.get().onTimeout(0, 0)

        Thread.currentThread().interrupt()
        restore(missingUri("gone.zip")).runJobOk()

        assertEquals(
            string(R.string.file_job_timeout_message), (status() as BackupStatus.RestoreFailed).message
        )
    }
}
