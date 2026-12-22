/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.File
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.AppPrivateStorage
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.util.getParcelableExtraSafe
import me.zhanghai.android.files.viewer.image.ImageViewerActivity
import me.zhanghai.android.files.viewer.pdf.PdfViewerActivity
import me.zhanghai.android.files.viewer.text.TextEditorInternalActivity
import me.zhanghai.android.files.viewer.video.VideoPlayerActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * Open, share and install hand a file to another app. From the background (as here) the hand-over waits in a
 * notification; the file goes through the private open cache, so the other app never sees the original path.
 */
class OpenShareFileJobTest : FileJobTestBase() {
    private val openCache: File
        get() = File(controller.get().cacheDir, AppPrivateStorage.OPEN_CACHE_DIRECTORY)

    @Before
    fun useTestFileSystemForPathsGet() {
        mockkStatic(Paths::class)
        every { Paths.get(any<String>(), *anyVararg<String>()) } answers { fs.getPath(firstArg()) }
    }

    @After
    fun restorePathsGet() {
        unmockkStatic(Paths::class)
        openCache.deleteRecursively()
    }

    private val notificationManager: NotificationManager
        get() = RuntimeEnvironment.getApplication().getSystemService(Context.NOTIFICATION_SERVICE)
            as NotificationManager

    /** The title and the intent of the one "ready to be ..." notification the job left. */
    private fun handOver(): Pair<String, Intent> {
        val notification = shadowOf(notificationManager).allNotifications.single()
        val title = notification.extras.getCharSequence("android.title").toString()
        return title to shadowOf(notification.contentIntent).savedIntent
    }

    /** The copies the jobs left in the open cache, by name, with their content. */
    private fun cachedCopies(): Map<String, String> =
        openCache.walkTopDown().filter { it.isFile }.associate { it.name to it.readText() }

    @Test
    fun openCopiesIntoAFolderOfItsOwnAndOffersTheTextEditor() {
        val note = file("note.txt", "hello")

        OpenFileJob(note.path(), MimeType("text/plain"), withChooser = false).runJobOk()

        assertEquals(mapOf("note.txt" to "hello"), cachedCopies())
        assertTrue(openCache.listFiles()!!.single().name.startsWith("open-"))
        val (title, intent) = handOver()
        assertEquals(string(R.string.file_open_from_background_title_format, "note.txt"), title)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(TextEditorInternalActivity::class.java.name, intent.component!!.className)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertTrue(intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0)
        // The other app gets the copy, never the original.
        assertTrue(intent.data.toString(), intent.data.toString().contains("open-"))
    }

    // #304: an entry of an archive opens in Ordo's own viewer, as a file outside an archive does, not in the
    // system's "Open with".
    @Test
    fun openHandsImagesVideosAndPdfsToOrdosOwnViewers() {
        val cases = listOf(
            Triple("photo.jpg", "image/jpeg", ImageViewerActivity::class.java),
            Triple("clip.mp4", "video/mp4", VideoPlayerActivity::class.java),
            Triple("doc.pdf", "application/pdf", PdfViewerActivity::class.java)
        )
        for ((name, type, viewer) in cases) {
            notificationManager.cancelAll()
            val source = file(name, "x")

            OpenFileJob(source.path(), MimeType(type), withChooser = false).runJobOk()

            assertEquals(name, viewer.name, handOver().second.component!!.className)
        }
    }

    @Test
    fun openWithChooserOffersOpenAsAndTheTextEditorFirst() {
        val note = file("note.txt", "hello")

        OpenFileJob(note.path(), MimeType("text/plain"), withChooser = true).runJobOk()

        val (_, intent) = handOver()
        assertEquals(Intent.ACTION_CHOOSER, intent.action)
        assertEquals(Intent.ACTION_VIEW, intent.getParcelableExtraSafe<Intent>(Intent.EXTRA_INTENT)!!.action)
        @Suppress("DEPRECATION")
        val initial = intent.getParcelableArrayExtra(Intent.EXTRA_INITIAL_INTENTS)!!.map { it as Intent }
        assertEquals(2, initial.size)
        assertEquals(TextEditorInternalActivity::class.java.name, initial[1].component!!.className)
    }

    @Test
    fun openOfAFolderThatCannotBeReadIsSkippedWithoutAHandOver() {
        val missing = File(folder.root, "gone.bin")
        val prompts = ScriptedPrompts().apply { answerErrors(FileJobErrorAction.NEGATIVE) }

        OpenFileJob(missing.path(), MimeType.ANY, withChooser = false).runJobOk(prompts)

        assertEquals(1, prompts.errors.size)
        assertEquals(0, shadowOf(notificationManager).allNotifications.size)
    }

    @Test
    fun installHandsTheApkToThePackageInstaller() {
        val apk = file("app.apk", "apk")

        InstallApkJob(apk.path()).runJobOk()

        assertEquals(mapOf("app.apk" to "apk"), cachedCopies())
        val (title, intent) = handOver()
        assertEquals(string(R.string.file_install_apk_from_background_title_format, "app.apk"), title)
        @Suppress("DEPRECATION")
        assertEquals(Intent.ACTION_INSTALL_PACKAGE, intent.action)
        assertEquals(MimeType.APK.value, intent.type)
    }

    @Test
    fun shareOfPlainFilesSendsThemWithoutACopy() {
        val a = file("a.jpg", "a")
        val b = file("b.jpg", "b")

        ShareFileJob(listOf(a.path(), b.path()), listOf(MimeType("image/jpeg"), MimeType("image/jpeg"))).runJobOk()

        assertEquals(emptyMap<String, String>(), cachedCopies())
        val (title, intent) = handOver()
        assertEquals(string(R.string.file_share_from_background_title_format, "a.jpg"), title)
        assertEquals(Intent.ACTION_CHOOSER, intent.action)
        val send = intent.getParcelableExtraSafe<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND_MULTIPLE, send.action)
        assertEquals("image/jpeg", send.type)
    }
}
