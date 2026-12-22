/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.video

import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Tracks
import java.io.File
import java.time.Duration
import java8.nio.file.spi.FileSystemProvider
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import me.zhanghai.android.files.filejob.NioTestFileSystem
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * "Video info" from the library reads a file's tracks with Media3's own extractors in a player that only prepares:
 * the sound track of a real MP3 fixture, nothing for a file no extractor knows.
 */
@RunWith(RobolectricTestRunner::class)
class VideoProbeTracksTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Before
    fun setUp() {
        useRobolectricApplication()
        if (FileSystemProvider.installedProviders().none { it.scheme == SCHEME }) {
            FileSystemProvider.installProvider(NioTestFileSystem().provider())
        }
    }

    @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
    private fun probe(file: File): Tracks? {
        val result = GlobalScope.async(Dispatchers.Main, CoroutineStart.UNDISPATCHED) {
            VideoInfo.probeTracks(RuntimeEnvironment.getApplication(), "$SCHEME://${file.absolutePath}")
        }
        val end = System.currentTimeMillis() + 20_000
        while (!result.isCompleted) {
            check(System.currentTimeMillis() < end) { "timed out probing ${file.name}" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            Thread.sleep(5)
        }
        return kotlinx.coroutines.runBlocking { result.await() }
    }

    @Test
    fun aRealFileShowsItsSoundTrack() {
        val song = File(temp.root, "Lied.mp3")
        javaClass.getResourceAsStream("/tags/song.mp3")!!.use { input -> song.outputStream().use(input::copyTo) }
        val tracks = probe(song)!!
        val audio = tracks.groups.single { it.type == C.TRACK_TYPE_AUDIO }
        assertEquals(MimeTypes.AUDIO_MPEG, audio.getTrackFormat(0).sampleMimeType)
        // The player only prepared: no track type was switched on.
        assertEquals(0, tracks.groups.count { it.isSelected })
    }

    @Test
    fun aFileNoExtractorKnowsGivesNothing() {
        val noise = File(temp.root, "Kaputt.mp4").apply { writeBytes(ByteArray(4_096)) }
        assertNull(probe(noise))
    }

    companion object {
        private const val SCHEME = "nio-test"
    }
}
