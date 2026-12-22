/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.saveas

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Looper
import java.time.Duration
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.R
import me.zhanghai.android.files.provider.content.ContentFileSystemProvider
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.theme.night.NightModeHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast

/**
 * "Save as" for another app's file: without a source or without the read grant it says so and closes; with one it
 * opens Ordo's own picker in Downloads under the file's name, and closes again when the picker is cancelled.
 */
@RunWith(RobolectricTestRunner::class)
class SaveAsScreenTest {
    @Before
    fun setUp() {
        useRobolectricApplication()
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
        // As the app installs it at start: another app's content:// file is a path of this provider.
        if (FileSystemProvider.installedProviders().none { it.scheme == "content" }) {
            FileSystemProvider.installProvider(ContentFileSystemProvider)
        }
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out: $what" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            Thread.sleep(5)
        }
    }

    private fun intent(data: Uri?, granted: Boolean = true) =
        Intent(RuntimeEnvironment.getApplication(), SaveAsActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .apply { if (data != null) setDataAndType(data, "application/pdf") }
            .apply { if (granted) addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }

    private val document = Uri.parse("content://other.app/document/Rechnung.pdf")

    @Test
    fun withoutASourceItSaysSoAndCloses() {
        val activity = Robolectric.buildActivity(SaveAsActivity::class.java, intent(null)).setup().get()
        assertTrue(activity.isFinishing)
        assertEquals(activity.getString(R.string.save_as_error), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aSourceWithoutTheReadGrantIsRefused() {
        val activity = Robolectric.buildActivity(SaveAsActivity::class.java, intent(document, granted = false))
            .setup().get()
        waitFor("the refusal") { activity.isFinishing }
        assertEquals(activity.getString(R.string.save_as_error), ShadowToast.getTextOfLatestToast())
        assertNull(shadowOf(activity).nextStartedActivityForResult)
    }

    @Test
    fun aGrantedSourceOpensThePickerAndACancelCloses() {
        val activity = Robolectric.buildActivity(SaveAsActivity::class.java, intent(document)).setup().get()
        waitFor("the picker") { shadowOf(activity).peekNextStartedActivityForResult() != null }
        val picker = shadowOf(activity).nextStartedActivityForResult
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, picker.intent.action)
        assertEquals("application/pdf", picker.intent.type)
        assertEquals("Rechnung.pdf", picker.intent.getStringExtra(Intent.EXTRA_TITLE))

        shadowOf(activity).receiveResult(picker.intent, Activity.RESULT_CANCELED, null)
        waitFor("closed") { activity.isFinishing }
    }
}
