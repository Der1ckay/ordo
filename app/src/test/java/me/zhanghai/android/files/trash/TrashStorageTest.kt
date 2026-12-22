/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.trash

import android.os.Environment
import android.os.Looper
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java8.nio.file.Paths
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.idleMainUntil
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * The trash on a real folder: what is listed, counted and purged. The device's /storage roots do not exist on the
 * JVM, so the primary storage root (a temporary folder here) is mapped onto /storage/emulated/0 for [Trash.rootOf];
 * every other rule (protected folders, forged paths) runs unchanged.
 */
@RunWith(RobolectricTestRunner::class)
class TrashStorageTest {
    private lateinit var root: String

    @Before
    fun setUp() {
        useRobolectricApplication()
        @Suppress("DEPRECATION")
        root = Environment.getExternalStorageDirectory().path
        File(root).mkdirs()
        mockStorageRoot(root)
        Settings.TRASH_ENABLED.putValue(true)
        Settings.TRASH_OFFER_PERMANENT.putValue(true)
        Settings.TRASH_RETENTION_DAYS.putValue("30")
    }

    @After
    fun tearDown() {
        unmockkObject(Trash)
        File(root, Trash.DIRECTORY_NAME).deleteRecursively()
    }

    private fun trashFile(name: String, deletedAt: Long, content: String = name, originalPath: String = "$root/$name") =
        TrashEntry("$deletedAt-${name.hashCode()}", root, originalPath, deletedAt).also { entry ->
            entry.file.parentFile!!.mkdirs()
            entry.infoFile.parentFile!!.mkdirs()
            entry.file.writeText(content)
            entry.infoFile.outputStream().use { Trash.formatInfo(originalPath, deletedAt).store(it, null) }
        }

    @Test
    fun entriesAreListedNewestFirst() {
        trashFile("old.txt", 1_000)
        trashFile("new.txt", 3_000)
        trashFile("mid.txt", 2_000)
        assertEquals(listOf("new.txt", "mid.txt", "old.txt"), Trash.entries().map { it.name })
        assertEquals("$root/mid.txt", Trash.entries()[1].originalPath)
    }

    @Test
    fun forgedCorruptAndOrphanedInfoFilesAreNotListed() {
        trashFile("good.txt", 1_000)
        // Another app wrote an info file that would restore into app data or outside the volume.
        trashFile("evil1", 1_001, originalPath = "$root/Android/data/com.bank/x")
        trashFile("evil2", 1_002, originalPath = "$root/../../data/x")
        trashFile("evil3", 1_003, originalPath = "/data/local/tmp/x")
        // A Properties file with a broken \u escape.
        val corrupt = trashFile("corrupt.txt", 1_004)
        corrupt.infoFile.writeText("path=\\uZZZZ\ndeletedAt=1\n")
        // No deletion time.
        val noTime = trashFile("notime.txt", 1_005)
        noTime.infoFile.writeText("path=$root/notime.txt\n")
        // The trashed file itself is gone.
        trashFile("orphan.txt", 1_006).file.delete()
        // Not an info file at all.
        File(Trash.infoDir(root), "stray.tmp").writeText("path=$root/stray\ndeletedAt=1\n")
        assertEquals(listOf("good.txt"), Trash.entries().map { it.name })
    }

    @Test
    fun noTrashFolderMeansNoEntries() {
        assertEquals(emptyList<TrashEntry>(), Trash.entries())
        assertEquals(Trash.Summary(0, 0), Trash.summary())
    }

    @Test
    fun purgeDeletesOnlyEntriesPastTheRetention() {
        val day = 24L * 60 * 60 * 1000
        val now = 100 * day
        val expired = trashFile("expired.txt", now - 31 * day)
        val expiredFolder = TrashEntry("${now - 40 * day}-dir", root, "$root/Old", now - 40 * day).also {
            File(it.file, "sub").mkdirs()
            File(it.file, "sub/a.jpg").writeText("a")
            it.infoFile.outputStream().use { out -> Trash.formatInfo(it.originalPath, it.deletedAt).store(out, null) }
        }
        val kept = trashFile("kept.txt", now - 29 * day)
        Trash.purgeExpired(now)
        assertFalse(expired.file.exists())
        assertFalse(expired.infoFile.exists())
        assertFalse(expiredFolder.file.exists())
        assertFalse(expiredFolder.infoFile.exists())
        assertTrue(kept.file.exists())
        assertTrue(kept.infoFile.exists())
        assertEquals(listOf("kept.txt"), Trash.entries().map { it.name })
    }

    @Test
    fun purgeKeepsEverythingWhenRetentionIsOffOrUnreadable() {
        val entry = trashFile("ancient.txt", 0)
        Settings.TRASH_RETENTION_DAYS.putValue("0")
        Trash.purgeExpired(Long.MAX_VALUE / 2)
        assertTrue(entry.file.exists())
        Settings.TRASH_RETENTION_DAYS.putValue("never")
        Trash.purgeExpired(Long.MAX_VALUE / 2)
        assertTrue(entry.file.exists())
        assertTrue(entry.infoFile.exists())
    }

    @Test
    fun purgeNeverTouchesForgedEntries() {
        // An expired info file pointing outside the volume: neither listed nor deleted, the file stays.
        val forged = trashFile("forged", 0, originalPath = "/data/system/x")
        Trash.purgeExpired(Long.MAX_VALUE / 2)
        assertTrue(forged.file.exists())
        assertTrue(forged.infoFile.exists())
    }

    @Test(timeout = 30_000)
    fun infoFilesNamedAfterTheTrashFoldersAreNeitherListedNorPurged() {
        val kept = trashFile("kept.txt", 0)
        // "...info" gives the id "..", the trash folder itself; "..info" and ".info" give "." and "", its files folder.
        for (name in listOf("...info", "..info", ".info")) {
            File(Trash.infoDir(root), name).outputStream().use {
                Trash.formatInfo("$root/Download/photo.jpg", 0).store(it, null)
            }
        }
        assertEquals(listOf("kept.txt"), Trash.entries().map { it.name })
        Trash.purgeExpired(Long.MAX_VALUE / 2)
        assertTrue(Trash.filesDir(root).isDirectory)
        assertTrue(File(Trash.infoDir(root), "...info").exists())
        assertFalse(kept.file.exists())
    }

    @Test
    fun summaryCountsEntriesAndFolderContents() {
        trashFile("a.txt", 1, content = "12345")
        TrashEntry("2-dir", root, "$root/Dir", 2).also {
            File(it.file, "x").mkdirs()
            File(it.file, "x/b.bin").writeBytes(ByteArray(10))
            it.infoFile.outputStream().use { out -> Trash.formatInfo(it.originalPath, it.deletedAt).store(out, null) }
        }
        assertEquals(Trash.Summary(2, 15), Trash.summary())
    }

    @Test
    fun summaryIsReadAgainOnceTheInfoFolderChanged() {
        val later = Long.MAX_VALUE / 2
        trashFile("a.txt", 1, content = "12345")
        assertEquals(Trash.Summary(1, 5), Trash.summary(later))
        // Cached: a change that does not touch the info folder is not seen.
        Trash.entries().single().file.writeText("1234567890")
        assertEquals(Trash.Summary(1, 5), Trash.summary(later))
        val infoDir = Trash.infoDir(root)
        trashFile("b.txt", 2, content = "123")
        infoDir.setLastModified(infoDir.lastModified() + 1_000)
        assertEquals(Trash.Summary(2, 13), Trash.summary(later))
    }

    @Test(timeout = 30_000)
    fun summaryOfARecentlyChangedFolderIsNotCached() {
        val infoDir = Trash.infoDir(root)
        trashFile("a.txt", 1, content = "12345")
        val mtime = infoDir.lastModified()
        assertEquals(Trash.Summary(1, 5), Trash.summary(mtime + 1_000))
        // A second entry within the same mtime tick (FAT keeps 2 s) leaves the folder's mtime as it was.
        trashFile("b.txt", 2, content = "123")
        infoDir.setLastModified(mtime)
        assertEquals(Trash.Summary(2, 8), Trash.summary(mtime + 1_500))
    }

    @Test(timeout = 30_000)
    fun purgeWaitsForARestoreOfTheSameEntry() {
        val entry = trashFile("old.txt", 0, content = "keep me")
        val restored = File(root, "old.txt")
        val purge = Thread { Trash.purgeExpired(Long.MAX_VALUE / 2) }
        synchronized(Trash.entryLock) {
            purge.start()
            // The purge reaches the entry while the restore holds it.
            while (purge.isAlive && purge.state != Thread.State.BLOCKED) Thread.sleep(5)
            assertTrue(entry.file.renameTo(restored))
            entry.infoFile.delete()
        }
        purge.join()
        assertEquals("keep me", restored.readText())
        restored.delete()
    }

    @Test(timeout = 30_000)
    fun aSlowerEarlierLoadDoesNotPutBackEntriesThatAreGone() {
        val entry = trashFile("a.txt", 1)
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val calls = AtomicInteger()
        try {
            // The first load is still reading while the entry is restored and a second load ends first.
            every { Trash.entries() } answers {
                if (calls.getAndIncrement() == 0) {
                    started.countDown()
                    listOf(entry).also { release.await() }
                } else {
                    emptyList()
                }
            }
            val viewModel = TrashViewModel()
            // Only once the first load is reading; cancelled before that, it would never read at all.
            assertTrue(started.await(10, TimeUnit.SECONDS))
            viewModel.reload()
            idleMainUntil { viewModel.isLoading.value == false }
            assertEquals(emptyList<TrashItem>(), viewModel.items.value)
            release.countDown()
            Thread.sleep(200)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(emptyList<TrashItem>(), viewModel.items.value)
        } finally {
            release.countDown()
        }
    }

    @Test
    fun deleteOfferFollowsTheSettingsAndWhatCanBeTrashed() {
        val inside = Paths.get("$root/DCIM/a.jpg")
        val appData = Paths.get("$root/Android/data/com.example/a")
        assertTrue(Trash.canTrash(inside))
        assertFalse(Trash.canTrash(appData))
        assertFalse(Trash.canTrash(Paths.get("/data/local/tmp/a")))
        assertEquals(DeleteOffer.TRASH_OR_PERMANENT, Trash.deleteOffer(listOf(inside)))
        // One file that cannot go to the trash makes the whole delete permanent.
        assertEquals(DeleteOffer.PERMANENT, Trash.deleteOffer(listOf(inside, appData)))
        Settings.TRASH_OFFER_PERMANENT.putValue(false)
        assertEquals(DeleteOffer.TRASH, Trash.deleteOffer(listOf(inside)))
        Settings.TRASH_ENABLED.putValue(false)
        assertFalse(Trash.isEnabled)
        assertEquals(DeleteOffer.PERMANENT, Trash.deleteOffer(listOf(inside)))
    }

    @Test
    fun primaryRootIsAlwaysATrashRoot() {
        assertEquals(root, Trash.roots().first())
        assertEquals(File(root, ".OrdoTrash/files"), Trash.filesDir(root))
        assertNull(Trash.rootOf("$root/.OrdoTrash/files/1-a"))
    }

    companion object {
        private const val DEVICE_ROOT = "/storage/emulated/0"

        /** [root] obeys the same rules as the device's primary storage. */
        fun mockStorageRoot(root: String) {
            mockkObject(Trash)
            every { Trash.rootOf(any()) } answers {
                val path = firstArg<String>()
                if (path.startsWith("$root/")) {
                    Trash.rootOf(DEVICE_ROOT + path.substring(root.length))?.let { root }
                } else {
                    callOriginal()
                }
            }
        }
    }
}
