/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.coil

import coil.size.Scale
import java8.nio.file.attribute.BasicFileAttributes
import java8.nio.file.attribute.FileTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.TimeUnit

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class VideoThumbnailCacheTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun `same file revision and rendering reuses key across rebind and restart`() {
        fun key() = thumbnailKey("file:///storage/emulated/0/a.mp4", 100, 1234, "128x128:FILL")
        assertEquals(key(), key())
        val original = key()
        assertNotEquals(original, thumbnailKey("file:///storage/emulated/0/b.mp4", 100, 1234, "128x128:FILL"))
        assertNotEquals(original, thumbnailKey("file:///storage/emulated/0/a.mp4", 101, 1234, "128x128:FILL"))
        assertNotEquals(original, thumbnailKey("file:///storage/emulated/0/a.mp4", 100, 1235, "128x128:FILL"))
        assertNotEquals(original, thumbnailKey("file:///storage/emulated/0/a.mp4", 100, 1234, "512x288:FILL"))
        assertNotEquals(original, thumbnailKey("file:///storage/emulated/0/a.mp4", 100, 1234, "128x128:FIT"))
        assertNotEquals(original, thumbnailKey("content://vault/a.mp4", 100, 1234, "128x128:FILL"))
    }

    @Test fun `vault and decrypted private files including public symlinks are never persisted`() {
        val public = temporary.newFolder("storage")
        val private = temporary.newFolder("private")
        val vault = File(private, "no_backup/vault/video").apply { parentFile.mkdirs(); writeText("encrypted") }
        val decrypted = File(private, "cache/vault-open/video.mp4").apply { parentFile.mkdirs(); writeText("plain") }
        val link = File(public, "alias.mp4")
        Files.createSymbolicLink(link.toPath(), decrypted.toPath())
        val sibling = temporary.newFolder("storage-other")
        val cacheDirectory = File(private, "cache/thumbnails")
        val cache = VideoThumbnailCache(cacheDirectory)
        listOf(vault, decrypted, link, File(private, "cache/other.mp4"), File(sibling, "a.mp4"),
            File(public, "Android/data/app/cache/decrypted.mp4"), File(public, "vault/a.mp4"),
            File(public, "../private/cache/vault-open/video.mp4")
        ).forEach { file ->
            val allowed = canPersistVideoThumbnail(file, listOf(public))
            assertFalse(file.path, allowed)
            cache.write(file.path, allowed, byteArrayOf(1, 2, 3))
            assertNull(cache.read(file.path, allowed))
        }
        // Non-Linux paths (VaultProvider, documents, archives, network) are passed as null by the fetcher.
        val providerAllowed = canPersistVideoThumbnail(null, listOf(public))
        assertFalse(providerAllowed)
        cache.write("content://app.vault/token", providerAllowed, byteArrayOf(4, 5, 6))
        assertNull(cache.read("content://app.vault/token", providerAllowed))
        assertFalse(cacheDirectory.exists())
        assertTrue(canPersistVideoThumbnail(File(public, "Movies/a.mp4"), listOf(public)))
        assertTrue(canPersistVideoThumbnail(File(public, "Movies/vault-holiday.mp4"), listOf(public)))
    }

    @Test fun `disk entry survives a new cache instance and changed metadata misses`() {
        val directory = temporary.newFolder("cache")
        val key = thumbnailKey("file:///a.mp4", 100, 1, "128x128:FILL")
        val bytes = byteArrayOf(1, 2, 3)
        VideoThumbnailCache(directory).write(key, true, bytes)
        // The first instance is no longer used, as when a process exits after a committed write.
        val restarted = VideoThumbnailCache(directory)
        assertArrayEquals(bytes, restarted.read(key, true))
        assertNull(restarted.read(thumbnailKey("file:///a.mp4", 100, 2, "128x128:FILL"), true))
        assertNull(restarted.read(key, false))
    }

    @Test fun `disk cache evicts old entries when its byte budget is exhausted`() = runTest {
        val cache = VideoThumbnailCache(temporary.newFolder("bounded"), 8, StandardTestDispatcher(testScheduler))
        cache.write("old", true, ByteArray(6) { 1 })
        cache.write("new", true, ByteArray(6) { 2 })
        runCurrent()
        assertNull(cache.read("old", true))
        assertArrayEquals(ByteArray(6) { 2 }, cache.read("new", true))
    }

    @Test fun `MediaStore compares size and timestamps at second granularity`() {
        assertTrue(isCurrentVideoThumbnail(100, 4, 100, 4000))
        assertFalse(isCurrentVideoThumbnail(99, 4, 100, 4000))
        assertFalse(isCurrentVideoThumbnail(100, 3, 100, 4000))
        assertFalse(isCurrentVideoThumbnail(100, 5, 100, 4000))
        assertTrue(isCurrentVideoThumbnail(100, 4, 100, 4001))
        assertTrue(isCurrentVideoThumbnail(100, 4, 100, 4999))
        assertFalse(isCurrentVideoThumbnail(100, 4, 100, 5000))
        assertFalse(isCurrentVideoThumbnail(100, 4, 100, 3999))
        assertFalse(isCurrentVideoThumbnail(99, 4, 100, 4001))
        assertFalse(isCurrentVideoThumbnail(100, 0, 100, -1))
        assertFalse(isCurrentVideoThumbnail(100, -1, 100, -1000))
    }

    @Test fun `write guard uses fresh provider attributes at their original precision`() {
        for (time in listOf(FileTime.fromMillis(4000), FileTime.from(4_123_456_789, TimeUnit.NANOSECONDS))) {
            val original = attributes(100, time)
            var reads = 0
            assertTrue(isVideoThumbnailSourceCurrent(original) { reads++; attributes(100, time) })
            assertEquals(1, reads)
            assertFalse(isVideoThumbnailSourceCurrent(original) { attributes(101, time) })
            assertFalse(isVideoThumbnailSourceCurrent(original) {
                attributes(100, FileTime.from(time.to(TimeUnit.NANOSECONDS) + 1, TimeUnit.NANOSECONDS))
            })
            assertFalse(isVideoThumbnailSourceCurrent(original) { throw IOException("File disappeared") })
            assertFalse(isVideoThumbnailSourceCurrent(original) { throw SecurityException("Access revoked") })
        }
    }

    @Test fun `only current user volumes persist with case insensitive private segments`() {
        val storage = temporary.newFolder("volumes")
        val primary = File(storage, "emulated/10")
        val card = File(storage, "ABCD-1234")
        val roots = videoThumbnailRoots(listOf(
            File(primary, "Android/data/app/files"), null, File(card, "Android/data/app/files"),
            File(storage, "unexpected/files")
        ))
        assertEquals(listOf(primary, card), roots)
        for (root in roots) {
            listOf("android/data/app/a.mp4", "ANDROID/ObB/app/a.mp4", "Movies/VAULT/a.mp4",
                "VaUlT-OpEn/a.mp4").forEach {
                assertFalse(it, canPersistVideoThumbnail(File(root, it), roots))
            }
            listOf("Movies/a.mp4", ".OrdoTrash/a.mp4", "Android/media/app/a.mp4", "Movies/vault-holiday.mp4")
                .forEach { assertTrue(it, canPersistVideoThumbnail(File(root, it), roots)) }
        }
        assertFalse(canPersistVideoThumbnail(File(storage, "emulated/0/Movies/a.mp4"), roots))
        assertFalse(canPersistVideoThumbnail(File(storage, "emulated/11/Movies/a.mp4"), roots))
        assertFalse(canPersistVideoThumbnail(File(storage, "unlisted-card/Movies/a.mp4"), roots))
        assertFalse(canPersistVideoThumbnail(File(primary, "Movies/a.mp4"), emptyList()))
        primary.mkdirs()
        val alias = File(primary, "other-user")
        Files.createSymbolicLink(alias.toPath(), File(storage, "emulated/11").apply { mkdirs() }.toPath())
        assertFalse(canPersistVideoThumbnail(File(alias, "Movies/a.mp4"), roots))
    }

    @Test fun `fit and fill shrink large frames but never enlarge small frames`() {
        for (scale in Scale.values()) {
            assertEquals(64 to 32, videoThumbnailSize(64, 32, 128, 128, scale))
            assertEquals(128 to 128, videoThumbnailSize(128, 128, 128, 128, scale))
        }
        assertEquals(128 to 64, videoThumbnailSize(1920, 960, 128, 128, Scale.FIT))
        assertEquals(256 to 128, videoThumbnailSize(1920, 960, 128, 128, Scale.FILL))
        assertEquals(64 to 256, videoThumbnailSize(64, 256, 128, 128, Scale.FILL))
        assertEquals(1 to 128, videoThumbnailSize(1, 1920, 128, 128, Scale.FIT))
    }

    @Test fun `timeout returns while native work keeps its permit and providers cannot starve local work`() = runTest {
        val work = VideoThumbnailWork()
        val finish = CompletableDeferred<Unit>()
        val results = mutableListOf<Int?>()
        var providerQueued = false
        var localQueued = false
        val hung = listOf(false, true, true).map { local ->
            launch {
                results += work.run(local) {
                    withContext(NonCancellable) { finish.await() }
                    1
                }
            }
        }
        runCurrent()
        advanceTimeBy(9_999)
        runCurrent()
        assertTrue(hung.none { it.isCompleted })
        advanceTimeBy(1)
        runCurrent()
        assertTrue(hung.all { it.isCompleted })
        assertEquals(listOf(null, null, null), results)
        val provider = launch { work.run(local = false) { providerQueued = true } }
        val local = launch { work.run { localQueued = true } }
        runCurrent()
        assertFalse(providerQueued)
        assertFalse(localQueued)
        finish.complete(Unit)
        provider.join()
        local.join()
        assertTrue(providerQueued)
        assertTrue(localQueued)
    }

    @Test fun `stalled provider leaves both local permits available and queued requests time out`() = runTest {
        val work = VideoThumbnailWork()
        val finish = CompletableDeferred<Unit>()
        val remote = launch { work.run(local = false) { withContext(NonCancellable) { finish.await() } } }
        runCurrent()
        var localStarted = 0
        val locals = List(2) { launch { work.run { localStarted++; finish.await() } } }
        var queuedStarted = false
        val queued = launch { work.run(local = false) { queuedStarted = true } }
        runCurrent()
        assertEquals(2, localStarted)
        advanceTimeBy(10_000)
        runCurrent()
        assertTrue(queued.isCompleted)
        assertFalse(queuedStarted)
        finish.complete(Unit)
        runCurrent()
        remote.join()
        locals.forEach { it.join() }
        assertFalse(queuedStarted)
    }

    @Test fun `only two jobs decode and a cancelled queued row never starts`() = runTest {
        val work = VideoThumbnailWork()
        val finish = CompletableDeferred<Unit>()
        var active = 0
        var peak = 0
        var started = 0
        val jobs = List(8) {
            launch {
                work.run {
                    started++
                    active++
                    peak = maxOf(peak, active)
                    try { finish.await() } finally { active-- }
                }
            }
        }
        runCurrent()
        assertEquals(2, started)
        jobs.last().cancel()
        finish.complete(Unit)
        jobs.forEach { it.join() }
        assertEquals(2, peak)
        assertEquals(7, started)
        assertEquals(0, active)
    }

    @Test fun `cancelled running request releases its permit for later rows`() = runTest {
        val work = VideoThumbnailWork(1)
        val running = launch { work.run { CompletableDeferred<Unit>().await() } }
        runCurrent()
        var ran = false
        val next = launch { work.run { ran = true } }
        runCurrent()
        assertFalse(ran)
        running.cancel()
        next.join()
        assertTrue(ran)
    }

    private fun attributes(size: Long, modified: FileTime) = object : BasicFileAttributes {
        override fun lastModifiedTime() = modified
        override fun lastAccessTime() = modified
        override fun creationTime() = modified
        override fun isRegularFile() = true
        override fun isDirectory() = false
        override fun isSymbolicLink() = false
        override fun isOther() = false
        override fun size() = size
        override fun fileKey(): Any? = null
    }
}
