/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.audio

import android.app.AppOpsManager
import android.content.DialogInterface
import android.os.Environment
import android.os.Looper
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.Toolbar
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.CollapsingToolbarLayout
import com.google.android.material.tabs.TabLayout
import java.io.File
import java.time.Duration
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.theme.night.NightModeHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowEnvironment

/**
 * The music library's own lists on [MusicLauncherScreenTest.FakeMediaStore]: selected songs into the favourites and
 * into a new playlist (real M3U8 files in Music/Playlists), the playlist's page and its deletion, and the side menu's
 * history sections.
 */
@RunWith(RobolectricTestRunner::class)
class MusicLauncherPlaylistsTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val controllers = mutableListOf<ActivityController<MusicLauncherActivity>>()

    @Before
    fun setUp() {
        useRobolectricApplication()
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
        ShadowEnvironment.addExternalDir("emulated")
        RuntimeEnvironment.getApplication().let {
            shadowOf(it).setComponentNameAndServiceForBindService(
                android.content.ComponentName(it, me.zhanghai.android.files.player.AudioPlaybackService::class.java),
                android.os.Binder()
            )
        }
        Robolectric.setupContentProvider(MusicLauncherScreenTest.FakeMediaStore::class.java, MediaStore.AUTHORITY)
        temp.newFolder("Musik", "Album")
        fun song(file: String, title: String, artist: String, album: String, albumId: Long, track: Int) = mapOf(
            MediaStore.Audio.Media.DATA to File(temp.root, "Musik/Album/$file").apply { createNewFile() }.path,
            MediaStore.Audio.Media.TITLE to title, MediaStore.Audio.Media.ARTIST to artist,
            MediaStore.Audio.Media.ALBUM to album, MediaStore.Audio.Media.ALBUM_ID to albumId,
            MediaStore.Audio.Media.DURATION to 185_000L, MediaStore.Audio.Media.TRACK to track,
            MediaStore.Audio.Media.MIME_TYPE to "audio/mpeg", MediaStore.Audio.Media.YEAR to 2020,
            MediaStore.Audio.Media.DATE_ADDED to 1_700_000_000L, MediaStore.Audio.Media.DATE_MODIFIED to 1_700_000_000L,
            MediaStore.Audio.Media.SIZE to 4_000_000L, MediaStore.Audio.Media.GENRE to "Pop"
        )
        MusicLauncherScreenTest.FakeMediaStore.songs = listOf(
            song("01.mp3", "Erstes Lied", "Anna", "Sommer", 1, 1),
            song("02.mp3", "Zweites Lied", "Anna", "Sommer", 1, 2),
            song("03.mp3", "Drittes Lied", "Ben", "Winter", 2, 1)
        )
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context.getSystemService(AppOpsManager::class.java)).setMode(
            "android:manage_external_storage", context.applicationInfo.uid, context.packageName,
            AppOpsManager.MODE_ALLOWED
        )
    }

    @After
    fun tearDown() {
        controllers.forEach { runCatching { it.pause().stop().destroy() } }
        MusicLauncherScreenTest.FakeMediaStore.songs = emptyList()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out: $what" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            Thread.sleep(5)
        }
    }

    private fun launch(): MusicLauncherActivity {
        val controller = Robolectric.buildActivity(MusicLauncherActivity::class.java).setup()
        controllers += controller
        return controller.get()
    }

    private val playlistDir: File
        get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Playlists")

    private fun MusicLauncherActivity.list() = findViewById<RecyclerView>(R.id.recyclerView)

    private fun View.texts(): List<String> = when (this) {
        is TextView -> listOf(text.toString())
        is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).takeIf { child -> child.isShown }?.texts().orEmpty() }
        else -> emptyList()
    }

    private fun MusicLauncherActivity.shown(): List<String> = list().texts()

    private fun MusicLauncherActivity.waitForText(text: String) = waitFor("\"$text\" in the list") { text in shown() }

    private fun View.withText(text: String): View? = when {
        this is TextView && this.text.toString() == text -> this
        this is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).withText(text) }
        else -> null
    }

    private fun MusicLauncherActivity.row(text: String): View {
        waitForText(text)
        var view: View = list().withText(text)!!
        while (view.parent !== list()) view = view.parent as View
        return view
    }

    private fun MusicLauncherActivity.selectTab(index: Int) {
        findViewById<TabLayout>(R.id.tabs).getTabAt(index)!!.select()
        idle()
    }

    private fun MusicLauncherActivity.toolbarAction(id: Int) {
        findViewById<Toolbar>(R.id.toolbar).menu.performIdentifierAction(id, 0)
        idle()
    }

    private fun MusicLauncherActivity.emptyText() = findViewById<TextView>(R.id.emptyText)

    /** The collapsing bar draws the section's name; the toolbar's own title stays empty. */
    private fun MusicLauncherActivity.title(): String =
        (findViewById<Toolbar>(R.id.toolbar).parent as CollapsingToolbarLayout).title.toString()

    private fun latestDialog(): AlertDialog = ShadowDialog.getLatestDialog() as AlertDialog

    @Test
    fun selectedSongsGoIntoTheFavorites() {
        val activity = launch()
        activity.row("Erstes Lied").performLongClick()
        activity.row("Drittes Lied").performClick()
        idle()
        activity.toolbarAction(R.id.actionSelectionFavorite)
        waitFor("the favorites file") { File(playlistDir, "Favorites.m3u8").exists() }
        activity.selectTab(4)
        activity.waitForText("Erstes Lied")
        waitFor("only the favorites") { activity.shown().let { "Drittes Lied" in it && "Zweites Lied" !in it } }
    }

    @Test
    fun aNewPlaylistFromTheSelectionOpensAndIsDeletedAgain() {
        val activity = launch()
        activity.row("Zweites Lied").performLongClick()
        idle()
        activity.toolbarAction(R.id.actionSelectionPlaylist)
        // "New playlist" comes first, before the existing lists.
        val pick = latestDialog()
        assertEquals(activity.getString(R.string.music_playlist_new), pick.listView.adapter.getItem(0).toString())
        pick.listView.performItemClick(null, 0, 0)
        idle()
        val naming = latestDialog()
        fun input(view: View): EditText? = when (view) {
            is EditText -> view
            is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { input(view.getChildAt(it)) }
            else -> null
        }
        input(naming.window!!.decorView)!!.setText("Roadtrip")
        naming.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        waitFor("the playlist file") { File(playlistDir, "Roadtrip.m3u8").exists() }
        assertTrue(File(playlistDir, "Roadtrip.m3u8").readText().contains("02.mp3"))

        activity.selectTab(3)
        activity.row("Roadtrip").performClick()
        activity.waitForText("Zweites Lied")
        assertFalse("Erstes Lied" in activity.shown())
        val toolbar = activity.findViewById<Toolbar>(R.id.toolbar)
        assertTrue(toolbar.menu.findItem(R.id.actionDeletePlaylist).isVisible)

        activity.toolbarAction(R.id.actionDeletePlaylist)
        latestDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        waitFor("the file gone") { !File(playlistDir, "Roadtrip.m3u8").exists() }
        waitFor("no playlists") {
            activity.emptyText().isShown && activity.emptyText().text == activity.getString(R.string.music_playlists_empty)
        }
    }

    @Test
    fun aSecondPlaylistIsOfferedAndAddedTo() {
        playlistDir.mkdirs()
        File(playlistDir, "Abend.m3u8").writeText("#EXTM3U\n")
        val activity = launch()
        activity.row("Drittes Lied").performLongClick()
        idle()
        activity.toolbarAction(R.id.actionSelectionPlaylist)
        val pick = latestDialog()
        assertEquals("Abend", pick.listView.adapter.getItem(1).toString())
        pick.listView.performItemClick(null, 1, 1)
        waitFor("the song in the list") { File(playlistDir, "Abend.m3u8").readText().contains("03.mp3") }
    }

    @Test
    fun theSideMenuOpensTheHistoryAndBringsTheLibraryBack() {
        val activity = launch()
        activity.waitForText("Erstes Lied")
        fun navigate(title: Int) {
            val decor = activity.window.decorView
            var view = decor.withText(activity.getString(title))!!
            while (!view.isClickable) view = view.parent as View
            view.performClick()
            idle()
        }
        navigate(R.string.music_nav_recent)
        waitFor("the empty history") {
            activity.emptyText().isShown && activity.emptyText().text == activity.getString(R.string.music_history_empty)
        }
        assertEquals(activity.getString(R.string.music_nav_recent), activity.title())
        assertFalse(activity.findViewById<View>(R.id.tabs).isShown)
        navigate(R.string.music_nav_most)
        assertEquals(activity.getString(R.string.music_nav_most), activity.title())
        navigate(R.string.music_nav_library)
        activity.waitForText("Erstes Lied")
        assertTrue(activity.findViewById<View>(R.id.tabs).isShown)
    }
}
