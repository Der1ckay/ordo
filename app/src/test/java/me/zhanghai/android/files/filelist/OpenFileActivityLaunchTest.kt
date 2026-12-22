/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.appcompat.app.AlertDialog
import io.mockk.every
import io.mockk.unmockkObject
import java.io.File
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.fileProviderUri
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.idleMainUntil
import me.zhanghai.android.files.theme.night.NightModeHelper
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.trash.Trash
import me.zhanghai.android.files.trash.TrashStorageTest
import me.zhanghai.android.files.util.extraPath
import me.zhanghai.android.files.viewer.audio.AudioPlayerActivity
import me.zhanghai.android.files.viewer.image.ImageViewerActivity
import me.zhanghai.android.files.viewer.pdf.PdfViewerActivity
import me.zhanghai.android.files.viewer.text.TextEditorActivity
import me.zhanghai.android.files.viewer.video.VideoPlayerActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast

/** OpenFileActivity, the exported target of file shortcuts: which files it opens, in which viewer, and for whom. */
@RunWith(RobolectricTestRunner::class)
class OpenFileActivityLaunchTest {
    private lateinit var root: String
    private lateinit var controller: ActivityController<OpenFileActivity>
    private val controllers = mutableListOf<ActivityController<OpenFileActivity>>()

    private val activity: OpenFileActivity
        get() = controller.get()

    @Before
    fun setUp() {
        useRobolectricApplication()
        // As the app does at start: without it NightModeHelper keeps every activity of every test (3 MB each).
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
        @Suppress("DEPRECATION")
        root = Environment.getExternalStorageDirectory().path
        File(root).mkdirs()
        TrashStorageTest.mockStorageRoot(root)
        // Android/media under the test root is what it is under the device's storage.
        every { Trash.isSharedMedia(any()) } answers {
            val path = firstArg<String>()
            if (path.startsWith("$root/")) {
                Trash.isSharedMedia("/storage/emulated/0" + path.substring(root.length))
            } else {
                callOriginal()
            }
        }
    }

    @After
    fun tearDown() {
        controllers.forEach { it.pause().stop().destroy() }
        unmockkObject(Trash)
        File(root, "Download").deleteRecursively()
        File(root, "Android").deleteRecursively()
    }

    private fun shared(relativePath: String): File =
        File(root, relativePath).apply {
            parentFile!!.mkdirs()
            writeText("x")
        }

    private fun open(intent: Intent) {
        controller = Robolectric.buildActivity(OpenFileActivity::class.java, intent).setup()
        controllers += controller
    }

    private fun openAndWait(file: File, own: Boolean = false) {
        val path = Paths.get(file.path)
        open(
            if (own) {
                OpenFileActivity.createOwnIntent(path, MimeType.ANY)
            } else {
                OpenFileActivity.createIntent(path, MimeType.ANY)
            }
        )
        idleMainUntil { activity.isFinishing || ShadowDialog.getLatestDialog()?.isShowing == true }
    }

    private fun started(): Intent? = shadowOf(activity).nextStartedActivity

    private fun unavailableToastShown() =
        ShadowToast.getTextOfLatestToast() == activity.getString(R.string.file_open_unavailable)

    @Test
    fun anIntentWithoutAPathClosesAtOnce() {
        open(Intent(RuntimeEnvironment.getApplication(), OpenFileActivity::class.java))

        assertTrue(activity.isFinishing)
        assertNull(started())
    }

    @Test
    fun aTextFileOpensInTheEditorAsAFileUri() {
        val file = shared("Download/notes.txt")

        openAndWait(file)

        val intent = started()!!
        assertEquals(TextEditorActivity::class.java.name, intent.component!!.className)
        assertEquals(Uri.fromFile(File(file.canonicalPath)), intent.data)
        assertTrue(activity.isFinishing)
    }

    @Test
    fun eachMediaTypeOpensInOrdosOwnViewer() {
        val cases = listOf(
            "photo.jpg" to ImageViewerActivity::class.java,
            "paper.pdf" to PdfViewerActivity::class.java,
            "song.mp3" to AudioPlayerActivity::class.java,
            "clip.mp4" to VideoPlayerActivity::class.java
        )
        for ((name, viewer) in cases) {
            val file = shared("Download/$name")
            openAndWait(file)

            val intent = started()!!
            assertEquals(name, viewer.name, intent.component!!.className)
            val path = Paths.get(file.canonicalPath)
            assertEquals(name, path.fileProviderUri, intent.data)
            assertEquals(name, path, intent.extraPath)
        }
    }

    @Test
    fun aFileOutsideSharedStorageIsRefusedWithAMessage() {
        val outside = File.createTempFile("private", ".txt").apply { deleteOnExit() }

        openAndWait(outside)

        assertNull(started())
        assertTrue(unavailableToastShown())
    }

    @Test
    fun aFolderIsNotOpened() {
        val folder = File(root, "Download/Folder").apply { mkdirs() }

        openAndWait(folder)

        assertNull(started())
        assertTrue(unavailableToastShown())
    }

    @Test
    fun messengerMediaOpensOnlyForOrdoAndOnlyInItsViewers() {
        val photo = shared("Android/media/com.whatsapp/WhatsApp/Media/a.jpg")
        val document = shared("Android/media/com.whatsapp/WhatsApp/Media/b.pdf")

        // Another app must not make Ordo hand out a messenger's files.
        openAndWait(photo)
        assertNull(started())
        assertTrue(unavailableToastShown())

        openAndWait(photo, own = true)
        assertEquals(ImageViewerActivity::class.java.name, started()!!.component!!.className)

        // Not a picture, video or song: no grant leaves the app.
        ShadowToast.reset()
        openAndWait(document, own = true)
        assertNull(started())
        assertTrue(unavailableToastShown())
    }

    @Test
    fun anApkFromAnotherAppIsOnlyShownInside() {
        val apk = shared("Download/app.apk")
        Settings.OPEN_APK_DEFAULT_ACTION.putValue(OpenApkDefaultAction.INSTALL)

        openAndWait(apk)

        val intent = started()!!
        assertEquals(FileListActivity::class.java.name, intent.component!!.className)
        assertFalse(intent.action == Intent.ACTION_INSTALL_PACKAGE)
    }

    @Test
    fun anApkFromOrdoInstallsWhenThatIsTheDefault() {
        val apk = shared("Download/app.apk")
        Settings.OPEN_APK_DEFAULT_ACTION.putValue(OpenApkDefaultAction.INSTALL)

        openAndWait(apk, own = true)

        val intent = started()!!
        assertEquals(Intent.ACTION_INSTALL_PACKAGE, intent.action)
        assertEquals(Paths.get(apk.canonicalPath).fileProviderUri, intent.data)
    }

    @Test
    fun anApkFromOrdoAsksWhenThatIsTheDefaultAndStaysOpenMeanwhile() {
        val apk = shared("Download/app.apk")
        Settings.OPEN_APK_DEFAULT_ACTION.putValue(OpenApkDefaultAction.ASK)

        openAndWait(apk, own = true)

        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertTrue(dialog.isShowing)
        assertFalse(activity.isFinishing)
        assertNull(started())

        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        idleMainUntil { activity.isFinishing }
        assertEquals(FileListActivity::class.java.name, started()!!.component!!.className)
    }
}
