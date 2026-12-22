/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.audio

import android.app.AppOpsManager
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.widget.SearchView
import androidx.appcompat.widget.Toolbar
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.tabs.TabLayout
import java.time.Duration
import me.zhanghai.android.files.R
import me.zhanghai.android.files.theme.night.NightModeHelper
import me.zhanghai.android.files.testing.useRobolectricApplication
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
import org.robolectric.shadows.ShadowEnvironment

/** The music library screen on a MediaStore stand-in: tabs, an album page, search, selection and the access gate. */
@RunWith(RobolectricTestRunner::class)
class MusicLauncherScreenTest {
    @get:Rule
    val temp = TemporaryFolder()

    /** MediaStore's audio table as the library queries it; every other table is empty. */
    class FakeMediaStore : ContentProvider() {
        override fun onCreate() = true

        override fun query(
            uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?
        ): Cursor {
            val columns = projection ?: arrayOf(MediaStore.Audio.Media.DATA)
            return MatrixCursor(columns).apply {
                if (uri.pathSegments.takeLast(2) == listOf("audio", "media")) {
                    songs.forEach { song -> addRow(columns.map { song[it] ?: 0 }) }
                }
            }
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0

        companion object {
            var songs: List<Map<String, Any?>> = emptyList()
        }
    }

    private val controllers = mutableListOf<ActivityController<MusicLauncherActivity>>()

    @Before
    fun setUp() {
        useRobolectricApplication()
        // As the app does at start: without it NightModeHelper keeps every activity of every test.
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
        // Environment.isExternalStorageManager() asks about the first external folder, Robolectric has none.
        ShadowEnvironment.addExternalDir("emulated")
        // Robolectric connects every bound service with a null name, which Media3 rejects; this one never answers.
        RuntimeEnvironment.getApplication().let {
            shadowOf(it).setComponentNameAndServiceForBindService(
                android.content.ComponentName(it, me.zhanghai.android.files.player.AudioPlaybackService::class.java),
                android.os.Binder()
            )
        }
        Robolectric.setupContentProvider(FakeMediaStore::class.java, MediaStore.AUTHORITY)
        val album = temp.newFolder("Musik", "Album")
        fun song(file: String, title: String, artist: String, album: String, albumId: Long, track: Int) = mapOf(
            MediaStore.Audio.Media.DATA to java.io.File(this.temp.root, "Musik/Album/$file").apply { createNewFile() }.path,
            MediaStore.Audio.Media.TITLE to title, MediaStore.Audio.Media.ARTIST to artist,
            MediaStore.Audio.Media.ALBUM to album, MediaStore.Audio.Media.ALBUM_ID to albumId,
            MediaStore.Audio.Media.DURATION to 185_000L, MediaStore.Audio.Media.TRACK to track,
            MediaStore.Audio.Media.MIME_TYPE to "audio/mpeg", MediaStore.Audio.Media.YEAR to 2020,
            MediaStore.Audio.Media.DATE_ADDED to 1_700_000_000L, MediaStore.Audio.Media.DATE_MODIFIED to 1_700_000_000L,
            MediaStore.Audio.Media.SIZE to 4_000_000L, MediaStore.Audio.Media.GENRE to "Pop"
        )
        check(album.isDirectory)
        FakeMediaStore.songs = listOf(
            song("01.mp3", "Erstes Lied", "Anna", "Sommer", 1, 1),
            song("02.mp3", "Zweites Lied", "Anna", "Sommer", 1, 2),
            song("03.mp3", "Drittes Lied", "Ben", "Winter", 2, 1)
        )
        setStorageAccess(true)
    }

    @After
    fun tearDown() {
        controllers.forEach { runCatching { it.pause().stop().destroy() } }
        FakeMediaStore.songs = emptyList()
    }

    private fun setStorageAccess(allowed: Boolean) {
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context.getSystemService(AppOpsManager::class.java)).setMode(
            "android:manage_external_storage", context.applicationInfo.uid, context.packageName,
            if (allowed) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_IGNORED
        )
    }

    private fun eventually(condition: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + 20_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            if (condition()) return true
            if (System.currentTimeMillis() > end) return false
            Thread.sleep(5)
        }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))

    private fun waitFor(what: String, condition: () -> Boolean) = check(eventually(condition)) { "timed out: $what" }

    private fun launch(): MusicLauncherActivity {
        val controller = Robolectric.buildActivity(MusicLauncherActivity::class.java).setup()
        controllers += controller
        return controller.get()
    }

    private fun MusicLauncherActivity.list() = findViewById<RecyclerView>(R.id.recyclerView)

    private fun View.texts(): List<String> = when (this) {
        is TextView -> listOf(text.toString())
        is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).takeIf { child -> child.isShown }?.texts().orEmpty() }
        else -> emptyList()
    }

    private fun MusicLauncherActivity.shown(): List<String> = list().texts()

    private fun MusicLauncherActivity.waitForText(text: String) = check(eventually { text in shown() }) {
        "\"$text\" not in ${shown()}: items ${list().adapter?.itemCount} children ${list().childCount} " +
            "shown ${list().isShown} size ${list().width}x${list().height}"
    }

    private fun MusicLauncherActivity.row(text: String): View {
        waitForText(text)
        var view: View = list().findViewWithTextIn(text)!!
        while (view.parent !== list()) view = view.parent as View
        return view
    }

    private fun MusicLauncherActivity.scrollToEnd() = list().scrollToPosition(list().adapter!!.itemCount - 1)

    private fun View.findViewWithTextIn(text: String): View? = when {
        this is TextView && this.text.toString() == text -> this
        this is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).findViewWithTextIn(text) }
        else -> null
    }

    private fun MusicLauncherActivity.selectTab(index: Int) {
        findViewById<TabLayout>(R.id.tabs).getTabAt(index)!!.select()
        idle()
    }

    @Test
    fun theSongsTabListsEverySongAndTheOtherTabsGroupThem() {
        val activity = launch()
        activity.waitForText("Erstes Lied")
        assertTrue(activity.shown().containsAll(listOf("Zweites Lied", "Drittes Lied")))
        activity.selectTab(1)
        activity.waitForText("Sommer")
        assertTrue("Winter" in activity.shown())
        activity.selectTab(2)
        activity.waitForText("Anna")
        assertTrue("Ben" in activity.shown())
        activity.selectTab(5)
        activity.waitForText("Album")
    }

    @Test
    fun anAlbumOpensItsPageAndBackClosesIt() {
        val activity = launch()
        activity.selectTab(1)
        activity.row("Sommer").performClick()
        // The page's header names the album and its artist once; the songs follow below it.
        activity.waitForText("2 songs · 6:10")
        activity.scrollToEnd()
        activity.waitForText("Zweites Lied")
        assertFalse("Drittes Lied" in activity.shown())
        activity.onBackPressedDispatcher.onBackPressed()
        activity.waitForText("Winter")
    }

    @Test
    fun anArtistOpensWithTheirSongs() {
        val activity = launch()
        activity.selectTab(2)
        activity.row("Ben").performClick()
        activity.waitForText("1 song · 3:05")
        activity.scrollToEnd()
        activity.waitForText("Drittes Lied")
        assertFalse("Erstes Lied" in activity.shown())
    }

    @Test
    fun searchFiltersTheSongs() {
        val activity = launch()
        activity.waitForText("Erstes Lied")
        val item = activity.findViewById<Toolbar>(R.id.toolbar).menu.findItem(R.id.actionSearch)
        item.expandActionView()
        (item.actionView as SearchView).setQuery("Dritt", false)
        waitFor("only the match") { activity.shown().let { "Drittes Lied" in it && "Erstes Lied" !in it } }
        (item.actionView as SearchView).setQuery("nichts davon", false)
        val empty = activity.findViewById<TextView>(R.id.emptyText)
        waitFor("no results") { empty.isShown && empty.text.contains("nichts davon") }
        item.collapseActionView()
        activity.waitForText("Erstes Lied")
    }

    @Test
    fun aLongPressSelectsAndTheCloseButtonClears() {
        val activity = launch()
        activity.row("Erstes Lied").performLongClick()
        val toolbar = activity.findViewById<Toolbar>(R.id.toolbar)
        waitFor("selection mode") { toolbar.navigationContentDescription == activity.getString(R.string.music_selection_close) }
        // While selecting, a tap adds a song instead of playing it.
        activity.row("Zweites Lied").performClick()
        idle()
        activity.onBackPressedDispatcher.onBackPressed()
        waitFor("selection cleared") {
            toolbar.navigationContentDescription == activity.getString(R.string.open_navigation_drawer)
        }
    }

    @Test
    fun emptyPlaylistsAndFavoritesSaySo() {
        val activity = launch()
        activity.waitForText("Erstes Lied")
        val empty = activity.findViewById<TextView>(R.id.emptyText)
        activity.selectTab(3)
        waitFor("playlists empty") { empty.isShown && empty.text == activity.getString(R.string.music_playlists_empty) }
        activity.selectTab(4)
        waitFor("favorites empty") { empty.isShown && empty.text == activity.getString(R.string.music_favorites_empty) }
    }

    @Test
    fun withoutAccessTheScreenAsksForIt() {
        setStorageAccess(false)
        val activity = launch()
        val button = activity.findViewById<View>(R.id.accessButton)
        waitFor("the access button") { button.isShown }
        assertEquals(activity.getString(R.string.music_access_message), activity.findViewById<TextView>(R.id.emptyText).text)
    }

    @Test
    fun aRecreatedScreenKeepsItsTab() {
        val activity = launch()
        activity.selectTab(2)
        activity.waitForText("Anna")
        controllers.single().recreate()
        val recreated = controllers.single().get()
        assertEquals(2, recreated.findViewById<TabLayout>(R.id.tabs).selectedTabPosition)
        recreated.waitForText("Ben")
    }
}
