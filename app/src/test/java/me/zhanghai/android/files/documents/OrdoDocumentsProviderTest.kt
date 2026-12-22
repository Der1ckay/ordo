/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.documents

import android.Manifest
import android.app.AppOpsManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Point
import android.net.Uri
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import java.io.File
import java.io.FileNotFoundException
import java8.nio.file.Paths
import me.zhanghai.android.files.navigation.BookmarkDirectory
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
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
import org.robolectric.shadows.ShadowEnvironment

/** What another app sees in the system file picker: only the bookmark folders and recent files, read-only. */
@RunWith(RobolectricTestRunner::class)
class OrdoDocumentsProviderTest {
    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var provider: OrdoDocumentsProvider
    private lateinit var storage: File
    private lateinit var music: File
    private lateinit var song: File
    private lateinit var secret: File
    private val recentRows = mutableListOf<File>()

    /** Stands in for MediaStore: answers the "recent files" query with [recentRows]. */
    class FakeMedia : ContentProvider() {
        override fun onCreate() = true
        override fun query(
            uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?
        ): Cursor {
            val columns = arrayOf("_id", "_data", "_display_name", "mime_type", "_size", "date_modified")
            return MatrixCursor(columns).also { cursor ->
                rows.forEachIndexed { index, file ->
                    cursor.addRow(arrayOf<Any?>(index + 1L, file.path, file.name, null, file.length(), 1000L + index))
                }
            }
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

        companion object {
            var rows: List<File> = emptyList()
        }
    }

    @Before
    fun setUp() {
        useRobolectricApplication()
        val application = RuntimeEnvironment.getApplication()
        // Environment.isExternalStorageManager() asks about the first external folder, Robolectric has none.
        ShadowEnvironment.addExternalDir("emulated")
        setAllFilesAccess(AppOpsManager.MODE_ALLOWED)
        shadowOf(application).grantPermissions(Manifest.permission.READ_EXTERNAL_STORAGE)
        storage = temp.newFolder("storage").canonicalFile
        music = File(storage, "Music").apply { mkdirs() }
        song = File(music, "song.mp3").apply { writeText("abc") }
        File(music, ".hidden.txt").writeText("x")
        File(music, "Album").apply { mkdirs() }
        secret = File(storage, "Secret").apply { mkdirs() }
        File(secret, "notes.txt").writeText("x")
        Settings.BOOKMARK_DIRECTORIES.putValue(listOf(BookmarkDirectory("My music", Paths.get(music.path))))
        FakeMedia.rows = emptyList()
        Robolectric.buildContentProvider(FakeMedia::class.java).create("media")
        provider = newProvider()
    }

    @After
    fun tearDown() {
        Settings.BOOKMARK_DIRECTORIES.putValue(emptyList())
        FakeMedia.rows = emptyList()
    }

    private fun setAllFilesAccess(mode: Int) {
        val application = RuntimeEnvironment.getApplication()
        shadowOf(application.getSystemService(AppOpsManager::class.java)).setMode(
            "android:manage_external_storage", application.applicationInfo.uid, application.packageName, mode
        )
    }

    private fun newProvider(): OrdoDocumentsProvider = OrdoDocumentsProvider().also {
        val info = ProviderInfo().apply {
            authority = RuntimeEnvironment.getApplication().packageName + ".documents"
            exported = true
            grantUriPermissions = true
            readPermission = Manifest.permission.MANAGE_DOCUMENTS
            writePermission = Manifest.permission.MANAGE_DOCUMENTS
        }
        it.attachInfo(RuntimeEnvironment.getApplication(), info)
    }

    private fun Cursor.column(name: String): List<String?> = use {
        val index = getColumnIndexOrThrow(name)
        buildList { while (moveToNext()) add(getString(index)) }
    }

    private fun children(parent: String): Cursor = provider.queryChildDocuments(parent, null, null as String?)

    private fun id(file: File) = OrdoDocumentIds.idOf(file)

    @Test
    fun theBookmarkPlaceIsOfferedAndSupportsTreeGrants() {
        val roots = provider.queryRoots(null)
        assertEquals(1, roots.count)
        roots.moveToFirst()
        assertEquals(OrdoDocumentIds.ROOT, roots.getString(roots.getColumnIndexOrThrow(Root.COLUMN_DOCUMENT_ID)))
        assertEquals(Root.FLAG_SUPPORTS_IS_CHILD, roots.getInt(roots.getColumnIndexOrThrow(Root.COLUMN_FLAGS)))
        roots.close()
    }

    @Test
    fun noPlacesWithoutFavouritesOrWithoutStorageAccess() {
        Settings.BOOKMARK_DIRECTORIES.putValue(emptyList())
        assertEquals(0, provider.queryRoots(null).count)
        assertEquals(emptyList<String?>(), children(OrdoDocumentIds.ROOT).column(Document.COLUMN_DOCUMENT_ID))

        Settings.BOOKMARK_DIRECTORIES.putValue(listOf(BookmarkDirectory(null, Paths.get(music.path))))
        setAllFilesAccess(AppOpsManager.MODE_IGNORED)
        assertEquals(0, provider.queryRoots(null).count)
    }

    @Test
    fun theRootListsTheBookmarkFolderUnderItsName() {
        val children = children(OrdoDocumentIds.ROOT)
        children.moveToFirst()
        assertEquals("My music", children.getString(children.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)))
        assertEquals(id(music), children.getString(children.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)))
        assertEquals(Document.MIME_TYPE_DIR, children.getString(children.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE)))
        children.close()
        // A bookmark without a name shows the folder name.
        Settings.BOOKMARK_DIRECTORIES.putValue(listOf(BookmarkDirectory(null, Paths.get(music.path))))
        assertEquals(listOf("Music"), children(OrdoDocumentIds.ROOT).column(Document.COLUMN_DISPLAY_NAME))
    }

    @Test
    fun aFolderListsItsVisibleChildrenOnly() {
        val names = children(id(music)).column(Document.COLUMN_DISPLAY_NAME)
        assertEquals(setOf("song.mp3", "Album"), names.toSet())
        val cursor = children(id(music))
        val flags = HashMap<String?, Int>()
        cursor.moveToPosition(-1)
        while (cursor.moveToNext()) {
            flags[cursor.getString(cursor.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME))] =
                cursor.getInt(cursor.getColumnIndexOrThrow(Document.COLUMN_FLAGS))
        }
        cursor.close()
        // Audio can show a cover, folders cannot.
        assertEquals(Document.FLAG_SUPPORTS_THUMBNAIL, flags["song.mp3"])
        assertEquals(0, flags["Album"])
    }

    @Test
    fun noIdLeadsOutsideTheFavourites() {
        val outside = listOf(
            id(secret), id(File(secret, "notes.txt")), "path:${music.path}/../Secret/notes.txt", "path:/etc/passwd",
            "bogus", "path:${File(music, ".hidden.txt").path}"
        )
        for (document in outside) {
            assertThrows(document, FileNotFoundException::class.java) { provider.queryDocument(document, null) }
            assertThrows(document, FileNotFoundException::class.java) { children(document) }
            assertThrows(document, FileNotFoundException::class.java) { provider.openDocument(document, "r", null) }
            assertThrows(document, FileNotFoundException::class.java) { provider.getDocumentType(document) }
            assertThrows(document, FileNotFoundException::class.java) { provider.openDocumentThumbnail(document, null, null) }
            assertFalse(document, provider.isChildDocument(OrdoDocumentIds.ROOT, document))
        }
    }

    @Test
    fun queryDocumentDescribesFilesAndThePlaces() {
        val cursor = provider.queryDocument(id(song), null)
        cursor.moveToFirst()
        assertEquals("song.mp3", cursor.getString(cursor.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)))
        assertEquals("audio/mpeg", cursor.getString(cursor.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE)))
        assertEquals(3L, cursor.getLong(cursor.getColumnIndexOrThrow(Document.COLUMN_SIZE)))
        cursor.close()
        // Read-only: no flag allows writing, deleting or renaming anywhere.
        val writeFlags = Document.FLAG_SUPPORTS_WRITE or Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME or
            Document.FLAG_DIR_SUPPORTS_CREATE
        for (document in listOf(id(song), id(music), OrdoDocumentIds.ROOT, OrdoDocumentIds.RECENT)) {
            assertTrue(provider.queryDocument(document, null).column(Document.COLUMN_FLAGS).all { it!!.toInt() and writeFlags == 0 })
        }
        assertEquals(Document.MIME_TYPE_DIR, provider.queryDocument(OrdoDocumentIds.ROOT, null).column(Document.COLUMN_MIME_TYPE).single())
        assertEquals(Document.MIME_TYPE_DIR, provider.getDocumentType(OrdoDocumentIds.RECENT))
        assertEquals(Document.MIME_TYPE_DIR, provider.getDocumentType(OrdoDocumentIds.ROOT))
        assertEquals("audio/mpeg", provider.getDocumentType(id(song)))
        File(music, "data.zzz").writeText("x")
        assertEquals("application/octet-stream", provider.getDocumentType(id(File(music, "data.zzz"))))
    }

    @Test
    fun openDocumentIsReadOnly() {
        provider.openDocument(id(song), "r", null).use { assertEquals(3L, it.statSize) }
        for (mode in listOf("w", "rw", "wt", "rwt", "wa")) {
            assertThrows(mode, SecurityException::class.java) { provider.openDocument(id(song), mode, null) }
        }
        assertEquals("abc", song.readText())
        assertThrows(FileNotFoundException::class.java) { provider.openDocument(id(File(music, "Album")), "r", null) }
    }

    @Test
    fun isChildDocumentFollowsTheFolderTree() {
        val album = File(music, "Album")
        val track = File(album, "t.mp3").apply { writeText("x") }
        assertTrue(provider.isChildDocument(OrdoDocumentIds.ROOT, id(song)))
        assertTrue(provider.isChildDocument(id(music), id(track)))
        assertTrue(provider.isChildDocument(id(album), id(track)))
        assertFalse(provider.isChildDocument(id(album), id(song)))
        assertFalse(provider.isChildDocument(id(music), id(secret)))
        assertFalse(provider.isChildDocument(id(secret), id(song)))
        assertFalse(provider.isChildDocument(OrdoDocumentIds.RECENT, id(song)))
    }

    @Test
    fun recentFilesAreAPlaceOfTheirOwnWithoutTreeGrant() {
        val photo = File(storage, "photo.png").apply { writeBytes(png(8, 8)) }
        // A file in a private folder never shows up, even when MediaStore knows it.
        val hidden = File(storage, "Android/data/other.app/x.txt").apply { parentFile!!.mkdirs(); writeText("x") }
        FakeMedia.rows = listOf(photo, hidden)
        provider = newProvider()

        val roots = provider.queryRoots(null)
        assertEquals(2, roots.count)
        roots.moveToPosition(1)
        assertEquals(OrdoDocumentIds.RECENT, roots.getString(roots.getColumnIndexOrThrow(Root.COLUMN_DOCUMENT_ID)))
        assertEquals(0, roots.getInt(roots.getColumnIndexOrThrow(Root.COLUMN_FLAGS)))
        roots.close()

        assertEquals(listOf(id(photo)), children(OrdoDocumentIds.RECENT).column(Document.COLUMN_DOCUMENT_ID))
        // A recent file can be read one by one, although it lies outside every favourite; its folder cannot.
        provider.openDocument(id(photo), "r", null).close()
        assertThrows(FileNotFoundException::class.java) { children(id(storage)) }
        assertThrows(FileNotFoundException::class.java) { provider.openDocument(id(hidden), "r", null) }
    }

    private fun png(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return java.io.ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    @Test
    fun aPictureGetsASmallJpegThumbnail() {
        val photo = File(music, "big.png").apply { writeBytes(png(2000, 1000)) }
        val descriptor = provider.openDocumentThumbnail(id(photo), Point(100, 100), null)
        val thumbnail = descriptor.createInputStream().use { BitmapFactory.decodeStream(it) }
        descriptor.close()
        assertNotNull(thumbnail)
        // Subsampled by powers of two, never in full and never above the 512 px limit.
        assertTrue(thumbnail.width <= 512 && thumbnail.height <= 512)
        assertTrue(thumbnail.width in 1..250)
        // Nothing piles up in the cache: the thumbnail file is unlinked once opened.
        val directory = File(RuntimeEnvironment.getApplication().cacheDir, "document-thumbnails")
        assertEquals(0, directory.listFiles()?.size ?: 0)
    }

    @Test
    fun noThumbnailForOtherFilesOrCancelledRequests() {
        assertThrows(FileNotFoundException::class.java) { provider.openDocumentThumbnail(id(File(music, "Album")), null, null) }
        val text = File(music, "a.txt").apply { writeText("x") }
        assertThrows(FileNotFoundException::class.java) { provider.openDocumentThumbnail(id(text), null, null) }
        val photo = File(music, "p.png").apply { writeBytes(png(10, 10)) }
        val signal = CancellationSignal().apply { cancel() }
        assertThrows(OperationCanceledException::class.java) { provider.openDocumentThumbnail(id(photo), null, signal) }
    }
}
