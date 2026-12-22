/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.filelist

import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.asMimeType
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.createIntent
import me.zhanghai.android.files.util.extraPath
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.viewer.text.TextEditorActivity
import me.zhanghai.android.files.viewer.text.TextEditorInternalActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

/** "Open as" and Edit hand a file to another app through a chooser; text goes to Ordo's own editor first. */
@RunWith(RobolectricTestRunner::class)
class OpenFileAsAndEditFileTest {
    @Before
    fun setUp() {
        useRobolectricApplication()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Suppress("DEPRECATION")
    private fun Intent.initialIntents(): Array<Intent> =
        (getParcelableArrayExtra(Intent.EXTRA_INITIAL_INTENTS) ?: emptyArray()).map { it as Intent }.toTypedArray()

    // ---- OpenFileAsDialogFragment

    private fun openAs(path: String): Pair<ActivityController<AppCompatActivity>, AlertDialog> {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles_Material3)
        controller.setup()
        OpenFileAsDialogFragment().putArgs(OpenFileAsDialogFragment.Args(Paths.get(path)))
            .show(controller.get().supportFragmentManager, "openAs")
        idle()
        val fragment = controller.get().supportFragmentManager.findFragmentByTag("openAs")
            as OpenFileAsDialogFragment
        return controller to (fragment.dialog as AlertDialog)
    }

    private fun AlertDialog.choose(index: Int) {
        listView.performItemClick(null, index, index.toLong())
        idle()
    }

    @Test
    fun openAsTitleNamesTheFileAndListsSixTypes() {
        val (controller, dialog) = openAs("/sdcard/Download/notes")
        val context = controller.get()
        val titleView = dialog.findViewById<android.widget.TextView>(androidx.appcompat.R.id.alertTitle)!!
        assertEquals("Open “notes” as", titleView.text.toString())
        val expected = listOf(
            R.string.file_open_as_type_text, R.string.file_open_as_type_image, R.string.file_open_as_type_audio,
            R.string.file_open_as_type_video, R.string.file_open_as_type_directory, R.string.file_open_as_type_any
        ).map { context.getString(it) }
        assertEquals(expected, (0 until dialog.listView.count).map { dialog.listView.adapter.getItem(it).toString() })
    }

    @Test
    fun openAsTextOffersOrdosEditorInTheChooser() {
        val (controller, dialog) = openAs("/sdcard/Download/notes")
        dialog.choose(0)
        val started = shadowOf(controller.get()).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, started.action)
        val inner = started.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_VIEW, inner.action)
        assertEquals("text/plain", inner.type)
        assertTrue(inner.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue(inner.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0)
        assertEquals(Paths.get("/sdcard/Download/notes"), inner.extraPath)
        val initial = started.initialIntents()
        assertEquals(1, initial.size)
        assertEquals(TextEditorInternalActivity::class.java.name, initial[0].component!!.className)
        assertEquals("text/plain", initial[0].type)
        assertEquals(inner.data, initial[0].data)
        assertTrue(controller.get().isFinishing)
    }

    @Test
    fun openAsKeepsTheExportedEditorOutOfTheChooser() {
        val (controller, dialog) = openAs("/sdcard/a.bin")
        dialog.choose(5)
        val started = shadowOf(controller.get()).nextStartedActivity
        @Suppress("DEPRECATION")
        val excluded = started.getParcelableArrayExtra(Intent.EXTRA_EXCLUDE_COMPONENTS)!!.map { it as ComponentName }
        assertEquals(
            listOf(ComponentName(controller.get(), TextEditorActivity::class.java)), excluded
        )
    }

    @Test
    fun openAsOtherTypesGoToTheChooserWithoutOrdosEditor() {
        val types = listOf(1 to "image/*", 2 to "audio/*", 3 to "video/*", 4 to MimeType.DIRECTORY.value, 5 to "*/*")
        for ((index, type) in types) {
            val (controller, dialog) = openAs("/sdcard/a.bin")
            dialog.choose(index)
            val started = shadowOf(controller.get()).nextStartedActivity
            assertEquals(type, Intent.ACTION_CHOOSER, started.action)
            val inner = started.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
            assertEquals(type, type, inner.type)
            assertEquals(type, 0, started.initialIntents().size)
            assertTrue(type, controller.get().isFinishing)
        }
    }

    @Test
    fun openAsCancelledStartsNothingAndFinishes() {
        val (controller, dialog) = openAs("/sdcard/a.bin")
        dialog.cancel()
        idle()
        assertNull(shadowOf(controller.get()).nextStartedActivity)
        assertTrue(controller.get().isFinishing)
    }

    @Test
    fun openAsWorksAfterRotationAndForAVeryLongName() {
        val name = "x".repeat(250)
        val (controller, _) = openAs("/sdcard/$name")
        controller.recreate()
        idle()
        val fragment = controller.get().supportFragmentManager.findFragmentByTag("openAs") as OpenFileAsDialogFragment
        val dialog = fragment.dialog as AlertDialog
        assertTrue(dialog.isShowing)
        dialog.choose(0)
        val started = shadowOf(controller.get()).nextStartedActivity
        assertEquals(Paths.get("/sdcard/$name"), started.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!.extraPath)
    }

    // ---- EditFileActivity

    private fun edit(mime: String, path: String = "/sdcard/Documents/a file.txt"): Pair<Intent?, EditFileActivity> {
        val intent = EditFileActivity::class.createIntent()
            .putArgs(EditFileActivity.Args(Paths.get(path), mime.asMimeType()))
        val controller = Robolectric.buildActivity(EditFileActivity::class.java, intent)
        controller.create()
        val activity = controller.get()
        return shadowOf(activity).nextStartedActivity to activity
    }

    @Test
    fun editTextOffersOrdosEditorInAChooser() {
        val (started, activity) = edit("text/plain")
        assertNotNull(started)
        assertEquals(Intent.ACTION_CHOOSER, started!!.action)
        val inner = started.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_EDIT, inner.action)
        assertEquals("text/plain", inner.type)
        assertTrue(inner.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0)
        val initial = started.initialIntents()
        assertEquals(1, initial.size)
        assertEquals(TextEditorInternalActivity::class.java.name, initial[0].component!!.className)
        assertEquals(Intent.ACTION_EDIT, initial[0].action)
        assertEquals(Paths.get("/sdcard/Documents/a file.txt"), initial[0].extraPath)
        assertTrue(activity.isFinishing)
    }

    @Test
    fun editOtherTypesStartTheEditIntentDirectly() {
        for (mime in listOf("image/png", "application/pdf")) {
            val (started, activity) = edit(mime)
            assertEquals(mime, Intent.ACTION_EDIT, started!!.action)
            assertEquals(mime, mime, started.type)
            assertFalse(mime, started.hasExtra(Intent.EXTRA_INTENT))
            assertTrue(mime, activity.isFinishing)
        }
    }

    @Test
    fun editUnknownTypeIsOfferedToAnyApp() {
        val (started, _) = edit("application/octet-stream")
        assertEquals(Intent.ACTION_EDIT, started!!.action)
        assertEquals("*/*", started.type)
    }

    @Test
    fun editCodeLikeTextTypesCountAsText() {
        for (mime in listOf("application/json", "text/x-python", "text/markdown", "application/xml")) {
            val (started, _) = edit(mime)
            assertEquals(mime, Intent.ACTION_CHOOSER, started!!.action)
        }
        assertFalse(edit("text/html").first!!.action == Intent.ACTION_CHOOSER)
    }
}
