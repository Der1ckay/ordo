/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.video

import android.app.AppOpsManager
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.appcompat.widget.SearchView
import androidx.appcompat.widget.Toolbar
import java.time.Duration
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.theme.night.NightModeHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowEnvironment

/** The video library screen with no videos (Robolectric's MediaStore has none): its empty texts, access and menu. */
@RunWith(RobolectricTestRunner::class)
class VideoLauncherScreenTest {
    private val controllers = mutableListOf<ActivityController<VideoLauncherActivity>>()

    @Before
    fun setUp() {
        useRobolectricApplication()
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
        ShadowEnvironment.addExternalDir("emulated")
    }

    @After
    fun tearDown() {
        controllers.forEach { runCatching { it.pause().stop().destroy() } }
    }

    private fun setStorageAccess(allowed: Boolean) {
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context.getSystemService(AppOpsManager::class.java)).setMode(
            "android:manage_external_storage", context.applicationInfo.uid, context.packageName,
            if (allowed) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_IGNORED
        )
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out: $what" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            Thread.sleep(5)
        }
    }

    private fun launch(): VideoLauncherActivity {
        val controller = Robolectric.buildActivity(VideoLauncherActivity::class.java).setup()
        controllers += controller
        return controller.get()
    }

    private fun VideoLauncherActivity.emptyText() = findViewById<TextView>(R.id.emptyText)

    @Test
    fun anEmptyLibrarySaysSo() {
        setStorageAccess(true)
        val activity = launch()
        waitFor("the empty text") {
            activity.emptyText().isShown && activity.emptyText().text == activity.getString(R.string.video_library_empty)
        }
        assertFalse(activity.findViewById<View>(R.id.accessButton).isShown)
    }

    @Test
    fun withoutAccessTheScreenAsksForIt() {
        setStorageAccess(false)
        val activity = launch()
        waitFor("the access button") { activity.findViewById<View>(R.id.accessButton).isShown }
        assertEquals(activity.getString(R.string.video_library_access_message), activity.emptyText().text)
    }

    @Test
    fun unwatchedOnlyIsAToggle() {
        setStorageAccess(true)
        val activity = launch()
        val toolbar = activity.findViewById<Toolbar>(R.id.toolbar)
        val item = toolbar.menu.findItem(R.id.actionUnwatchedOnly)
        assertFalse(item.isChecked)
        toolbar.menu.performIdentifierAction(R.id.actionUnwatchedOnly, 0)
        assertTrue(toolbar.menu.findItem(R.id.actionUnwatchedOnly).isChecked)
        toolbar.menu.performIdentifierAction(R.id.actionUnwatchedOnly, 0)
        assertFalse(toolbar.menu.findItem(R.id.actionUnwatchedOnly).isChecked)
    }

    @Test
    fun aSearchWithoutHitsSaysSo() {
        setStorageAccess(true)
        val activity = launch()
        val item = activity.findViewById<Toolbar>(R.id.toolbar).menu.findItem(R.id.actionSearch)
        item.expandActionView()
        (item.actionView as SearchView).setQuery("Urlaub", false)
        waitFor("no results") {
            activity.emptyText().text == activity.getString(R.string.video_library_no_results)
        }
        item.collapseActionView()
        waitFor("empty again") { activity.emptyText().text == activity.getString(R.string.video_library_empty) }
    }

    @Test
    fun aRecreatedScreenKeepsItsSearch() {
        setStorageAccess(true)
        val activity = launch()
        val item = activity.findViewById<Toolbar>(R.id.toolbar).menu.findItem(R.id.actionSearch)
        item.expandActionView()
        (item.actionView as SearchView).setQuery("Urlaub", false)
        controllers.single().recreate()
        val recreated = controllers.single().get()
        waitFor("the restored search") {
            recreated.emptyText().text == recreated.getString(R.string.video_library_no_results)
        }
    }
}
