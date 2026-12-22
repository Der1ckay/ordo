/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.audio

import android.media.MediaMetadataRetriever
import java.io.File
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.util.DataSource

/**
 * Songs from a folder MediaStore does not index ("More music folders"): read with their own tags, the folder name as
 * the album when they have none, and only playable audio, through [queryMusicBlocking] on Robolectric's (empty)
 * MediaStore.
 */
@RunWith(RobolectricTestRunner::class)
class MusicExtraFoldersTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Before
    fun setUp() {
        useRobolectricApplication()
    }

    @After
    fun tearDown() {
        // A process-wide setting: back to none for the next test.
        Settings.MUSIC_EXTRA_FOLDERS.putValue(emptySet())
    }

    private fun tag(file: File, key: Int, value: String) =
        ShadowMediaMetadataRetriever.addMetadata(DataSource.toDataSource(file.canonicalPath), key, value)

    @Test
    fun aSongInAnExtraFolderComesWithItsTags() {
        val folder = temp.newFolder("Hörbücher", "Krimi")
        val tagged = File(folder, "01 Kapitel.mp3").apply { writeBytes(ByteArray(64)) }
        val bare = File(folder, "02 Kapitel.mp3").apply { writeBytes(ByteArray(64)) }
        File(folder, "Cover.jpg").writeBytes(ByteArray(64))
        File(folder, "Notizen.txt").writeText("nicht abspielbar")
        tag(tagged, MediaMetadataRetriever.METADATA_KEY_TITLE, "Der Anfang")
        tag(tagged, MediaMetadataRetriever.METADATA_KEY_ARTIST, "Anna")
        tag(tagged, MediaMetadataRetriever.METADATA_KEY_ALBUM, "Krimi")
        tag(tagged, MediaMetadataRetriever.METADATA_KEY_DURATION, "185000")
        tag(tagged, MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER, "1/12")
        tag(tagged, MediaMetadataRetriever.METADATA_KEY_YEAR, "2019-05-01")
        tag(tagged, MediaMetadataRetriever.METADATA_KEY_GENRE, "Hörspiel")
        tag(bare, MediaMetadataRetriever.METADATA_KEY_DURATION, "60000")
        Settings.MUSIC_EXTRA_FOLDERS.putValue(setOf(temp.root.resolve("Hörbücher").path))

        val songs = queryMusicBlocking(RuntimeEnvironment.getApplication()).sortedBy { it.path }
        assertEquals(listOf(tagged.canonicalPath, bare.canonicalPath), songs.map { it.path })
        val first = songs[0]
        assertEquals("Der Anfang", first.title)
        assertEquals("Anna", first.artist)
        assertEquals("Krimi", first.album)
        assertEquals(185_000L, first.durationMs)
        assertEquals(1, first.track)
        assertEquals(2019, first.year)
        assertEquals("Hörspiel", first.genre)
        assertEquals(64L, first.sizeBytes)
        // Without tags: the file's name, no artist; the folder keeps its songs together as one album.
        val second = songs[1]
        assertEquals("02 Kapitel", second.title)
        assertNull(second.artist)
        assertEquals(0, second.track)
        assertEquals(60_000L, second.durationMs)
    }

    @Test
    fun withoutExtraFoldersOnlyMediaStoreCounts() {
        temp.newFile("Lied.mp3")
        assertEquals(emptyList<MusicSong>(), queryMusicBlocking(RuntimeEnvironment.getApplication()))
    }
}
