/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import android.app.NotificationManager
import android.content.Context
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import me.zhanghai.android.files.app.NotificationIds
import me.zhanghai.android.files.provider.common.PosixFileModeBit
import me.zhanghai.android.files.provider.common.PosixGroup
import me.zhanghai.android.files.provider.common.PosixUser
import me.zhanghai.android.files.testing.idleMainUntil
import me.zhanghai.android.files.vault.Vault
import me.zhanghai.android.files.vault.clearVault
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Jobs started the way the app starts them: on the service's worker threads, cancelled by interrupting them. */
class FileJobServiceTest : FileJobTestBase() {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    private val big = ByteArray(300_000) { it.toByte() }

    private fun awaitIdle() = idleMainUntil { FileJobService.runningJobCount == 0 }

    /** Starts copying a big file and holds the job inside it until the thread is interrupted. */
    private fun startBlockedCopy(finished: () -> Unit): Pair<File, File> {
        val source = File(dir("src"), "big.bin").apply { writeBytes(big) }
        val target = dir("target")
        val inside = CountDownLatch(1)
        fs.beforeRead = {
            inside.countDown()
            try {
                Thread.sleep(10_000)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        FileJobService.copy(listOf(source.path()), target.path(), context, finished)
        assertTrue(inside.await(5, TimeUnit.SECONDS))
        return source to target
    }

    @Test
    fun copyRunsOnTheWorkerAndReportsTheEnd() {
        val source = file("src/a.txt")
        val target = dir("target")
        var finished = false

        FileJobService.copy(listOf(source.path()), target.path(), context) { finished = true }
        idleMainUntil { finished && FileJobService.runningJobCount == 0 }

        assertEquals(mapOf("a.txt" to "src/a.txt"), tree(target))
    }

    @Test
    fun cancelFromTheNotificationStopsTheCopyWithoutAHalfFile() {
        var finished = false
        val (source, target) = startBlockedCopy { finished = true }
        // The progress notification carries the job id, its cancel button sends it to FileJobReceiver.
        val jobId = shadowOf(controller.get()).lastForegroundNotificationId

        FileJobReceiver().onReceive(context, FileJobReceiver.createIntent(jobId))
        idleMainUntil { finished && FileJobService.runningJobCount == 0 }

        assertEquals(emptyMap<String, String>(), tree(target))
        assertArrayEquals(big, source.readBytes())
    }

    @Test
    fun timeoutStopsTheServiceTellsTheUserAndCancelsTheCopy() {
        var finished = false
        val (source, target) = startBlockedCopy { finished = true }
        val service = controller.get()

        service.onTimeout(1, 0)
        controller.destroy()
        idleMainUntil { finished }

        assertTrue(service.isTimedOut)
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        assertNotNull(shadowOf(notificationManager).getNotification(NotificationIds.FILE_JOB_TIMEOUT))
        assertEquals(emptyMap<String, String>(), tree(target))
        assertArrayEquals(big, source.readBytes())
        controller = Robolectric.buildService(FileJobService::class.java).create()
    }

    @Test
    fun jobStartedBeforeTheServiceRunsOnceItIsCreated() {
        controller.destroy()
        val created = File(folder.root, "new.txt")

        FileJobService.create(created.path(), false, context)

        val started = shadowOf(RuntimeEnvironment.getApplication()).nextStartedService
        assertEquals(FileJobService::class.java.name, started.component!!.className)
        assertFalse(created.exists())
        controller = Robolectric.buildService(FileJobService::class.java).create()
        awaitIdle()
        idleMainUntil { created.exists() }
    }

    @Test
    fun everyEntryPointRunsItsJob() {
        val a = file("a.txt", "a")
        FileJobService.rename(a.path(), "b.txt", context)
        awaitIdle()
        val b = File(folder.root, "b.txt")
        assertEquals("a", b.readText())

        FileJobService.create(File(folder.root, "dir").path(), true, context)
        awaitIdle()
        FileJobService.move(listOf(b.path()), File(folder.root, "dir").path(), context)
        awaitIdle()
        val moved = File(folder.root, "dir/b.txt")
        assertTrue(moved.exists())

        FileJobService.save(moved.path(), File(folder.root, "saved.txt").path(), context)
        awaitIdle()
        var written: Boolean? = null
        FileJobService.write(File(folder.root, "w.txt").path(), "w".toByteArray(), context) { written = it }
        awaitIdle()
        idleMainUntil { written == true }

        val ownerOnly = setOf(PosixFileModeBit.OWNER_READ, PosixFileModeBit.OWNER_WRITE)
        FileJobService.setMode(moved.path(), ownerOnly, false, false, context)
        awaitIdle()
        val uid = java.nio.file.Files.getAttribute(moved.toPath(), "unix:uid") as Int
        val gid = java.nio.file.Files.getAttribute(moved.toPath(), "unix:gid") as Int
        FileJobService.setOwner(moved.path(), PosixUser(uid, null), false, context)
        FileJobService.setGroup(moved.path(), PosixGroup(gid, null), false, context)
        awaitIdle()

        clearVault()
        FileJobService.moveToVault(listOf(File(folder.root, "saved.txt").path()), context)
        awaitIdle()
        assertEquals(listOf("saved.txt"), Vault.store.entries().map { it.name })
        clearVault()

        FileJobService.delete(listOf(File(folder.root, "dir").path()), context, permanently = true)
        awaitIdle()
        idleMainUntil { !File(folder.root, "dir").exists() }

        assertEquals(mapOf("w.txt" to "w"), tree(folder.root))
    }
}
