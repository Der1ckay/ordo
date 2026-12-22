/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.filelist

import android.app.Activity
import android.content.Intent
import java8.nio.file.Paths
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.asMimeType
import me.zhanghai.android.files.home.HomeCategory
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.extraPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The intents that start the file list, and what the picker contracts hand back. */
@RunWith(RobolectricTestRunner::class)
class FileListActivityIntentsTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        useRobolectricApplication()
    }

    private fun Intent.target() = component!!.className

    @Test
    fun viewIntentOpensTheFolderAsOrdosOwnStart() {
        val folder = Paths.get("/storage/emulated/0/Pictures")
        val intent = FileListActivity.createViewIntent(folder)
        assertEquals(FileListActivity::class.java.name, intent.target())
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(folder, intent.extraPath)
        val (admitted, own) = FileListOrigin.admit(intent)
        assertTrue(own)
        assertFalse(admitted.hasExtra(FileListOrigin.EXTRA))
        assertEquals(folder, admitted.extraPath)
        // The stamp is single use.
        assertFalse(FileListOrigin.admit(intent).second)
    }

    @Test
    fun everyOwnIntentCarriesItsOwnStamp() {
        val path = Paths.get("/storage/emulated/0")
        val a = FileListActivity.createViewIntent(path).getStringExtra(FileListOrigin.EXTRA)
        val b = FileListActivity.createViewIntent(path).getStringExtra(FileListOrigin.EXTRA)
        assertNotNull(a)
        assertNotNull(b)
        assertFalse(a == b)
    }

    @Test
    fun launchIntentGoesThroughTheNotExportedLaunchActivity() {
        val path = Paths.get("/storage/emulated/0/Download")
        val intent = FileListActivity.createLaunchIntent(path)
        assertEquals(FileListLaunchActivity::class.java.name, intent.target())
        assertEquals(path, intent.extraPath)
        // Nothing that leaves the process holds a stamp.
        assertFalse(intent.hasExtra(FileListOrigin.EXTRA))
    }

    @Test
    fun showInFolderOpensTheParentAndAsksToFocusTheFile() {
        val file = Paths.get("/storage/emulated/0/Download/a b.txt")
        val intent = FileListActivity.createShowInFolderIntent(file)
        assertEquals(Paths.get("/storage/emulated/0/Download"), intent.extraPath)
        assertEquals(file.toUri().toString(), intent.getStringExtra(FileListActivity.EXTRA_FOCUS_PATH))
        assertTrue(FileListOrigin.admit(intent).second)
    }

    @Test
    fun showInFolderOfTheRootOpensTheRootItself() {
        val root = Paths.get("/")
        val intent = FileListActivity.createShowInFolderIntent(root)
        assertEquals(root, intent.extraPath)
        assertEquals(root.toUri().toString(), intent.getStringExtra(FileListActivity.EXTRA_FOCUS_PATH))
    }

    @Test
    fun categoryAndSearchIntentsAreStampedAndMarked() {
        for (category in HomeCategory.entries) {
            val intent = FileListActivity.createCategoryIntent(category)
            assertEquals(category.name, intent.getStringExtra(FileListActivity.EXTRA_HOME_CATEGORY))
            assertTrue(FileListOrigin.admit(intent).second)
        }
        val search = FileListActivity.createSearchIntent()
        assertTrue(search.getBooleanExtra(FileListActivity.EXTRA_SEARCH, false))
        assertEquals(FileListActivity::class.java.name, search.target())
        assertTrue(FileListOrigin.admit(search).second)
    }

    @Test
    fun anIntentFromOutsideIsNeverOwn() {
        val foreign = Intent(Intent.ACTION_VIEW).putExtra(FileListOrigin.EXTRA, "forged")
        assertFalse(FileListOrigin.admit(foreign).second)
        assertFalse(FileListOrigin.admit(Intent()).second)
    }

    @Test
    fun openFileContractAsksForTheGivenTypes() {
        val types = listOf("image/png".asMimeType(), "application/pdf".asMimeType())
        val intent = FileListActivity.OpenFileContract().createIntent(context, types)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
        assertEquals(MimeType.ANY.value, intent.type)
        assertTrue(intent.categories.contains(Intent.CATEGORY_OPENABLE))
        assertEquals(listOf("image/png", "application/pdf"), intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)!!.toList())
        assertTrue(FileListOrigin.admit(intent).second)
    }

    @Test
    fun openFileContractWithoutTypesAsksForNone() {
        val intent = FileListActivity.OpenFileContract().createIntent(context, emptyList())
        assertEquals(0, intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)!!.size)
    }

    @Test
    fun createFileContractCarriesTypeTitleAndFolder() {
        val folder = Paths.get("/storage/emulated/0/Documents")
        val intent = FileListActivity.CreateFileContract()
            .createIntent(context, Triple("text/plain".asMimeType(), "Notes.txt", folder))
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, intent.action)
        assertEquals("text/plain", intent.type)
        assertEquals("Notes.txt", intent.getStringExtra(Intent.EXTRA_TITLE))
        assertEquals(folder, intent.extraPath)
        assertTrue(intent.categories.contains(Intent.CATEGORY_OPENABLE))
    }

    @Test
    fun createFileContractLeavesOutWhatIsMissing() {
        val intent = FileListActivity.CreateFileContract()
            .createIntent(context, Triple("image/png".asMimeType(), null, null))
        assertFalse(intent.hasExtra(Intent.EXTRA_TITLE))
        assertNull(intent.extraPath)
    }

    @Test
    fun openDirectoryContractStartsAtTheGivenFolderOrNowhere() {
        val folder = Paths.get("/storage/emulated/0/DCIM")
        val withStart = FileListActivity.OpenDirectoryContract().createIntent(context, folder)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, withStart.action)
        assertEquals(folder, withStart.extraPath)
        val without = FileListActivity.OpenDirectoryContract().createIntent(context, null)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, without.action)
        assertNull(without.extraPath)
    }

    @Test
    fun contractsReturnThePickedPathOnlyForOk() {
        val picked = Paths.get("/storage/emulated/0/picked.txt")
        val result = Intent().apply { extraPath = picked }
        val open = FileListActivity.OpenFileContract()
        assertEquals(picked, open.parseResult(Activity.RESULT_OK, result))
        assertNull(open.parseResult(Activity.RESULT_CANCELED, result))
        assertNull(open.parseResult(Activity.RESULT_OK, null))
        assertNull(open.parseResult(Activity.RESULT_OK, Intent()))
        val create = FileListActivity.CreateFileContract()
        assertEquals(picked, create.parseResult(Activity.RESULT_OK, result))
        assertNull(create.parseResult(Activity.RESULT_CANCELED, result))
        assertNull(create.parseResult(Activity.RESULT_OK, null))
        val tree = FileListActivity.OpenDirectoryContract()
        assertEquals(picked, tree.parseResult(Activity.RESULT_OK, result))
        assertNull(tree.parseResult(Activity.RESULT_CANCELED, result))
        assertNull(tree.parseResult(Activity.RESULT_OK, null))
    }
}
