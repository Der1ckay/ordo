/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.extract

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.time.Duration
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.filelist.FileListActivity
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.theme.night.NightModeHelper
import me.zhanghai.android.files.util.extraPath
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
import org.robolectric.shadows.ShadowToast

/**
 * "Extract" for an archive another app shares: the copy into the cache while the grant holds, the folder picker, the
 * hand-off to the copy job, and every refusal (no grant, not an archive, a private file, a cancelled picker).
 */
@RunWith(RobolectricTestRunner::class)
class ExtractScreenTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val controllers = mutableListOf<ActivityController<ExtractActivity>>()

    @Before
    fun setUp() {
        useRobolectricApplication()
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
        archive = temp.newFile("Fotos.zip").apply { writeBytes(ByteArray(4096) { it.toByte() }) }
        Robolectric.setupContentProvider(ArchiveProvider::class.java, AUTHORITY)
    }

    @After
    fun tearDown() {
        controllers.forEach { runCatching { it.pause().stop().destroy() } }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out: $what" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            Thread.sleep(5)
        }
    }

    private fun launch(intent: Intent): ExtractActivity =
        Robolectric.buildActivity(ExtractActivity::class.java, intent).setup().also { controllers += it }.get()

    private fun shared(uri: Uri = Uri.parse("content://$AUTHORITY/Fotos.zip"), type: String = "application/zip") =
        Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    private fun cacheFiles(): List<File> =
        File(RuntimeEnvironment.getApplication().cacheDir, ExtractCache.DIRECTORY).walkTopDown().filter { it.isFile }
            .toList()

    private fun ExtractActivity.awaitPicker(): Intent {
        var picker: Intent? = null
        waitFor("the folder picker") {
            picker = shadowOf(this).peekNextStartedActivityForResult()?.intent
            picker != null
        }
        return shadowOf(this).nextStartedActivityForResult.intent.also { assertEquals(picker!!.action, it.action) }
    }

    @Test
    fun aSharedArchiveIsCopiedThenTheChosenFolderGetsTheJob() {
        val activity = launch(shared())
        val picker = activity.awaitPicker()
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, picker.action)
        // The picker names the archive, never a path.
        assertEquals("Fotos.zip", picker.getStringExtra(Intent.EXTRA_TITLE))
        val copy = cacheFiles().single()
        assertTrue(copy.readBytes().contentEquals(archive.readBytes()))

        val target = temp.newFolder("Ziel")
        shadowOf(activity).receiveResult(
            picker, Activity.RESULT_OK, Intent().apply { extraPath = Paths.get(target.path) }
        )
        waitFor("the extract to start") { activity.isFinishing }
        val list = shadowOf(activity).nextStartedActivity
        assertEquals(FileListActivity::class.java.name, list.component!!.className)
        assertEquals(Paths.get(target.path), list.extraPath)
    }

    @Test
    fun aCancelledPickerClosesAndDropsTheCopy() {
        val activity = launch(shared())
        val picker = activity.awaitPicker()
        assertEquals(1, cacheFiles().size)
        shadowOf(activity).receiveResult(picker, Activity.RESULT_CANCELED, null)
        waitFor("closed") { activity.isFinishing }
        // The closing screen lets go of its model, which deletes the copy.
        controllers.single().pause().stop().destroy()
        controllers.clear()
        waitFor("the copy dropped") { cacheFiles().isEmpty() }
    }

    @Test
    fun withoutTheReadGrantNothingIsCopied() {
        val intent = shared().setFlags(0)
        val activity = launch(intent)
        waitFor("closed") { activity.isFinishing }
        assertEquals(activity.getString(R.string.extract_open_with_error), ShadowToast.getTextOfLatestToast())
        assertTrue(cacheFiles().isEmpty())
    }

    @Test
    fun somethingThatIsNotAnArchiveIsRefused() {
        val activity = launch(shared(type = "text/plain"))
        waitFor("closed") { activity.isFinishing }
        assertEquals(activity.getString(R.string.extract_open_with_error), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aFileOutsideSharedStorageIsRefused() {
        val activity = launch(shared(Uri.fromFile(archive)))
        waitFor("closed") { activity.isFinishing }
        assertEquals(activity.getString(R.string.extract_open_with_error), ShadowToast.getTextOfLatestToast())
        assertFalse(shadowOf(activity).peekNextStartedActivityForResult() != null)
    }

    @Test
    fun anUnknownSchemeIsRefused() {
        val activity = launch(shared(Uri.parse("https://example.com/a.zip")))
        waitFor("closed") { activity.isFinishing }
        assertEquals(activity.getString(R.string.extract_open_with_error), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aRecreateWhileThePickerIsOpenKeepsTheCopyAndDoesNotAskTwice() {
        val controller = Robolectric.buildActivity(ExtractActivity::class.java, shared()).setup()
        controllers += controller
        controller.get().awaitPicker()
        controller.recreate()
        val recreated = controller.get()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        assertEquals(null, shadowOf(recreated).peekNextStartedActivityForResult())
        assertEquals(1, cacheFiles().size)
    }

    /** Serves [archive] like a file manager or mail app shares an attachment. */
    class ArchiveProvider : ContentProvider() {
        override fun onCreate() = true

        override fun query(
            uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply {
            addRow(arrayOf<Any>(archive.name, archive.length()))
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
            ParcelFileDescriptor.open(archive, ParcelFileDescriptor.MODE_READ_ONLY)

        override fun getType(uri: Uri) = "application/zip"
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }

    companion object {
        private const val AUTHORITY = "test.archives"
        lateinit var archive: File
    }
}
