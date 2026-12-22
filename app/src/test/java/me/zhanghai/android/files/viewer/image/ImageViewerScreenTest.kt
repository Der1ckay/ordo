/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.image

import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.Toolbar
import androidx.viewpager2.widget.ViewPager2
import java.io.File
import java.net.URI
import java.time.Duration
import java8.nio.file.Path
import java8.nio.file.Paths
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.R
import me.zhanghai.android.files.editor.image.EditRecipe
import me.zhanghai.android.files.editor.image.EditRecipeStore
import me.zhanghai.android.files.editor.image.ExposureOperation
import me.zhanghai.android.files.filejob.NioTestFileSystem
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.theme.night.NightModeHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
import org.robolectric.shadows.ShadowDialog

/**
 * The image viewer on real files (read through [NioTestFileSystem]): the launch token, paging, the bottom bar, share,
 * delete down to the last picture, a recreate after a delete, and launches from other apps.
 */
@RunWith(RobolectricTestRunner::class)
class ImageViewerScreenTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val controllers = mutableListOf<ActivityController<ImageViewerActivity>>()

    @Before
    fun setUp() {
        useRobolectricApplication()
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
        if (FileSystemProvider.installedProviders().none { it.scheme == SCHEME }) {
            FileSystemProvider.installProvider(NioTestFileSystem().provider())
        }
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

    private fun nio(file: File): Path = Paths.get(URI.create("$SCHEME://${file.absolutePath}"))

    /** A 1x1 PNG: a real picture header for the size probe. */
    private fun picture(name: String): File = temp.newFile(name).apply { writeBytes(PNG) }

    private fun intent() = Intent(RuntimeEnvironment.getApplication(), ImageViewerActivity::class.java)

    private fun launch(intent: Intent): ActivityController<ImageViewerActivity> =
        Robolectric.buildActivity(ImageViewerActivity::class.java, intent).setup().also { controllers += it }

    private fun launchPictures(vararg files: File, position: Int = 0): ImageViewerActivity {
        val intent = intent().also { ImageViewerActivity.putExtras(it, files.map(::nio), position) }
        val activity = launch(intent).get()
        waitFor("the pages") { activity.pager()?.adapter?.itemCount == files.size }
        return activity
    }

    private fun ImageViewerActivity.pager(): ViewPager2? = findViewById(R.id.viewPager)
    private fun ImageViewerActivity.toolbar(): Toolbar = findViewById(R.id.toolbar)

    private fun ImageViewerActivity.page(position: Int): View? =
        ((pager()!!.getChildAt(0) as androidx.recyclerview.widget.RecyclerView)
            .findViewHolderForAdapterPosition(position))?.itemView

    private fun latestDialog(): AlertDialog = ShadowDialog.getLatestDialog() as AlertDialog

    @Test
    fun theTokenOpensTheListAtTheChosenPicture() {
        val files = arrayOf(picture("a.png"), picture("b.png"), picture("c.png"))
        val activity = launchPictures(*files, position = 1)
        assertEquals(1, activity.pager()!!.currentItem)
        assertEquals("b.png", activity.title.toString())
        assertEquals("2/3", activity.toolbar().subtitle.toString())
        activity.pager()!!.setCurrentItem(2, false)
        waitFor("the third title") { activity.title.toString() == "c.png" }
        assertEquals("3/3", activity.toolbar().subtitle.toString())
    }

    @Test
    fun aSinglePictureHasNoCounter() {
        val activity = launchPictures(picture("only.png"))
        assertEquals("only.png", activity.title.toString())
        assertNull(activity.toolbar().subtitle)
    }

    @Test
    fun theBottomBarSharesAndDeletesButEditsOnlyLocalFiles() {
        val activity = launchPictures(picture("a.png"))
        assertTrue(activity.findViewById<View>(R.id.bottomBar).isShown)
        assertTrue(activity.findViewById<View>(R.id.shareButton).isShown)
        assertTrue(activity.findViewById<View>(R.id.deleteButton).isShown)
        // Not a Linux path: the editor writes next to the file and cannot.
        assertFalse(activity.findViewById<View>(R.id.editButton).isShown)
        val menu = activity.toolbar().menu
        assertTrue(menu.findItem(R.id.action_delete).isVisible)
        assertFalse(menu.findItem(R.id.action_edit_image).isVisible)
        assertFalse(menu.findItem(R.id.action_copy_image_settings).isVisible)
    }

    @Test
    fun shareHandsTheOriginalToAChooser() {
        val activity = launchPictures(picture("a.png"))
        activity.findViewById<View>(R.id.shareButton).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val chooser = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        @Suppress("DEPRECATION")
        val stream = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content", stream.scheme)
        assertTrue(stream.toString(), stream.toString().contains("a.png"))
    }

    @Test
    fun deletingWalksTheListDownAndTheLastOneCloses() {
        val first = picture("a.png")
        val second = picture("b.png")
        val activity = launchPictures(first, second)
        activity.findViewById<View>(R.id.deleteButton).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = latestDialog()
        assertTrue(dialog.isShowing)
        val message = dialog.findViewById<TextView>(android.R.id.message)!!.text.toString()
        assertTrue(message, message.contains("a.png"))
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        waitFor("the first file gone") { !first.exists() && activity.title.toString() == "b.png" }
        assertTrue(second.exists())
        assertNull(activity.toolbar().subtitle)

        activity.findViewById<View>(R.id.deleteButton).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        latestDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        waitFor("the viewer closed") { activity.isFinishing }
        assertFalse(second.exists())
    }

    @Test
    fun cancellingTheDeleteKeepsThePicture() {
        val file = picture("a.png")
        val activity = launchPictures(file, picture("b.png"))
        activity.toolbar().menu.performIdentifierAction(R.id.action_delete, 0)
        shadowOf(Looper.getMainLooper()).idle()
        latestDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        assertTrue(file.exists())
        assertEquals("1/2", activity.toolbar().subtitle.toString())
    }

    @Test
    fun aRecreateAfterADeleteKeepsTheShorterList() {
        val activity = launchPictures(picture("a.png"), picture("b.png"), picture("c.png"))
        activity.findViewById<View>(R.id.deleteButton).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        latestDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        waitFor("two left") { activity.toolbar().subtitle?.toString() == "1/2" }
        val controller = controllers.last()
        controller.recreate()
        val recreated = controller.get()
        waitFor("the recreated pages") { recreated.pager()?.adapter?.itemCount == 2 }
        assertEquals("b.png", recreated.title.toString())
        assertEquals("1/2", recreated.toolbar().subtitle.toString())
    }

    @Test
    fun aPictureThatCannotBeReadShowsWhy() {
        val missing = File(temp.root, "gone.png")
        val activity = launchPictures(missing)
        waitFor("the error") { activity.page(0)?.findViewById<TextView>(R.id.errorText)?.isShown == true }
        val error = activity.page(0)!!.findViewById<TextView>(R.id.errorText).text.toString()
        assertTrue(error, error.contains("gone.png"))
    }

    @Test
    fun anEditedPictureShowsTheEditAndHoldingShowsTheOriginal() {
        val file = picture("a.png")
        EditRecipeStore(temp.newFolder("recipes").toPath()).save(file.toPath(), EditRecipe(listOf(ExposureOperation(1f))))
        val activity = launchPictures(file)
        val chip = { activity.page(0)?.findViewById<View>(R.id.editedChip) }
        waitFor("the edit") { chip()?.isShown == true }
        val edited = activity.page(0)!!.findViewById<View>(R.id.editedImage)
        assertEquals(1f, edited.alpha)
        val down = android.os.SystemClock.uptimeMillis()
        edited.dispatchTouchEvent(MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, 10f, 10f, 0))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        assertEquals(0f, edited.alpha)
        assertFalse(chip()!!.isShown)
        edited.dispatchTouchEvent(MotionEvent.obtain(down, down + 400, MotionEvent.ACTION_UP, 10f, 10f, 0))
        assertEquals(1f, edited.alpha)
        assertTrue(chip()!!.isShown)
        // The original file is untouched: the edit is only a recipe beside it.
        assertTrue(file.readBytes().contentEquals(PNG))
    }

    @Test
    fun aPanoramaGoesToTheTiledViewAndAFailureThereShowsWhy() {
        // 9000 x 1000: too wide for one bitmap at full size, so the tiled decoder takes it (and here cannot read it).
        val file = temp.newFile("wide.png").apply { writeBytes(pngHeader(9000, 1000)) }
        val activity = launchPictures(file)
        waitFor("the error") { activity.page(0)?.findViewById<TextView>(R.id.errorText)?.isShown == true }
        assertFalse(activity.page(0)!!.findViewById<View>(R.id.image).isShown)
    }

    /** A PNG signature and header chunk claiming [width] x [height]; no pixel data. */
    private fun pngHeader(width: Int, height: Int): ByteArray {
        val chunk = java.nio.ByteBuffer.allocate(17).put("IHDR".toByteArray()).putInt(width).putInt(height)
            .put(8).put(6).put(0).put(0).put(0).array()
        val crc = java.util.zip.CRC32().apply { update(chunk) }.value.toInt()
        return java.nio.ByteBuffer.allocate(8 + 4 + 17 + 4)
            .put(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
            .putInt(13).put(chunk).putInt(crc).array()
    }

    @Test
    fun pathExtrasFromAnotherAppAreIgnored() {
        // Without the token from this process the list a foreign app names is dropped; nothing is left to show.
        val intent = intent().also { ImageViewerActivity.putExtras(it, listOf(nio(picture("a.png"))), 0) }
        ImageViewerLaunches.release(intent)
        val controller = launch(intent)
        waitFor("the viewer closed") { controller.get().isFinishing }
        assertNull(controller.get().pager()?.adapter)
    }

    @Test
    fun aForeignFileUriIntoTheAppDataCloses() {
        val context = RuntimeEnvironment.getApplication()
        val private = Uri.fromFile(File(context.applicationInfo.dataDir, "shared_prefs/secret.xml"))
        val controller = launch(intent().setData(private))
        waitFor("the viewer closed") { controller.get().isFinishing }
        assertTrue(controller.get().supportFragmentManager.fragments.isEmpty())
    }

    companion object {
        private const val SCHEME = "nio-test"

        private val PNG = java.util.Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII="
        )
    }
}
