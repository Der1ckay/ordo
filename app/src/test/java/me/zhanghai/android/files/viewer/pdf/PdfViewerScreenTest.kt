/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.pdf

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import androidx.appcompat.widget.Toolbar
import java.io.File
import java.io.FileNotFoundException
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

/** The PDF viewer's start: a missing, unreadable or broken document shows the error line instead of pages. */
@RunWith(RobolectricTestRunner::class)
class PdfViewerScreenTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val controllers = mutableListOf<ActivityController<PdfViewerActivity>>()

    @Before
    fun setUp() {
        useRobolectricApplication()
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
        document = temp.newFile("Rechnung.pdf")
        Robolectric.setupContentProvider(DocumentProvider::class.java, AUTHORITY)
    }

    @After
    fun tearDown() {
        controllers.forEach { runCatching { it.pause().stop().destroy() } }
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out: $what" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            Thread.sleep(5)
        }
    }

    private fun launch(data: Uri?): PdfViewerActivity {
        val intent = Intent(RuntimeEnvironment.getApplication(), PdfViewerActivity::class.java).setData(data)
        return Robolectric.buildActivity(PdfViewerActivity::class.java, intent).setup().also { controllers += it }.get()
    }

    private fun PdfViewerActivity.showsError(): Boolean =
        findViewById<View>(R.id.errorText).isShown && !findViewById<View>(R.id.viewPager).isShown

    @Test
    fun withoutADocumentTheErrorShows() {
        val activity = launch(null)
        waitFor("the error") { activity.showsError() }
    }

    @Test
    fun aDocumentThatCannotBeOpenedShowsTheError() {
        val activity = launch(Uri.parse("content://$AUTHORITY/missing.pdf"))
        waitFor("the error") { activity.showsError() }
    }

    @Test
    fun anOrdinaryDocumentIsNotSecuredAndUpCloses() {
        val activity = launch(Uri.parse("content://$AUTHORITY/missing.pdf"))
        waitFor("the error") { activity.showsError() }
        assertEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
        val toolbar = activity.findViewById<Toolbar>(R.id.toolbar)
        (0 until toolbar.childCount).map(toolbar::getChildAt).first { it is ImageButton }.performClick()
        assertTrue(activity.isFinishing)
    }

    /** Serves [document]; any other name is missing. */
    class DocumentProvider : ContentProvider() {
        override fun onCreate() = true

        override fun query(
            uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf(uri.lastPathSegment)) }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            if (uri.lastPathSegment != document.name) throw FileNotFoundException(uri.toString())
            return ParcelFileDescriptor.open(document, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        override fun getType(uri: Uri) = "application/pdf"
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }

    companion object {
        private const val AUTHORITY = "test.documents"
        lateinit var document: File
    }
}
