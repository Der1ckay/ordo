/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.text

import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.Toolbar
import java.io.File
import java.net.URI
import java.time.Duration
import java8.nio.file.Path
import java8.nio.file.Paths
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.R
import me.zhanghai.android.files.filejob.FileJobService
import me.zhanghai.android.files.filejob.NioTestFileSystem
import me.zhanghai.android.files.testing.idleMainUntil
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.theme.night.NightModeHelper
import me.zhanghai.android.files.util.extraPath
import org.junit.After
import org.junit.Assert.assertArrayEquals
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
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast

/**
 * The text editor on real files (read and written through [NioTestFileSystem]): reading, typing, saving through the
 * write job, the guards against losing typed text or file content, encodings, a recreate and refused launches.
 */
@RunWith(RobolectricTestRunner::class)
class TextEditorScreenTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val controllers = mutableListOf<ActivityController<TextEditorActivity>>()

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

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out: $what" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            Thread.sleep(5)
        }
    }

    private fun nio(file: File): Path = Paths.get(URI.create("$SCHEME://${file.absolutePath}"))

    private fun textFile(name: String, bytes: ByteArray): File = temp.newFile(name).apply { writeBytes(bytes) }

    private fun launch(intent: Intent): ActivityController<TextEditorActivity> =
        Robolectric.buildActivity(TextEditorActivity::class.java, intent).setup().also { controllers += it }

    private fun open(file: File): TextEditorActivity {
        val intent = Intent(RuntimeEnvironment.getApplication(), TextEditorActivity::class.java)
        intent.extraPath = nio(file)
        TextEditorActivity.markInternal(intent)
        val activity = launch(intent).get()
        waitFor("the text") { activity.textEdit()?.isShown == true }
        return activity
    }

    private fun TextEditorActivity.textEdit(): EditText? = findViewById(R.id.textEdit)
    private fun TextEditorActivity.menu() = findViewById<Toolbar>(R.id.toolbar).menu

    private fun TextEditorActivity.action(id: Int) {
        menu().performIdentifierAction(id, 0)
        idle()
    }

    private fun latestDialog(): AlertDialog = ShadowDialog.getLatestDialog() as AlertDialog

    private fun dialogMessage(): String =
        latestDialog().findViewById<TextView>(android.R.id.message)!!.text.toString()

    /**
     * Runs the write the editor handed to FileJobService (Robolectric starts no service). The service stays until
     * [done] too: on the slow CI runner the editor's result came after a job count of 0 (17.12.2026).
     */
    private fun runStartedJobs(done: () -> Boolean = { true }) {
        val service = Robolectric.buildService(FileJobService::class.java).create()
        idleMainUntil { FileJobService.runningJobCount == 0 && done() }
        service.destroy()
        idle()
    }

    @Test
    fun theFileIsReadAndTitled() {
        val activity = open(textFile("notes.txt", "Einkauf\nMilch".toByteArray()))
        assertEquals("Einkauf\nMilch", activity.textEdit()!!.text.toString())
        assertEquals("notes.txt", activity.title.toString())
        assertTrue(activity.menu().findItem(R.id.action_save).isEnabled)
    }

    @Test
    fun typingMarksTheTitleAndSaveWritesTheFile() {
        val file = textFile("notes.txt", "alt".toByteArray())
        val activity = open(file)
        activity.textEdit()!!.setText("neu äöü")
        idle()
        assertEquals("*notes.txt", activity.title.toString())
        activity.action(R.id.action_save)
        runStartedJobs { activity.title.toString() == "notes.txt" }
        assertEquals("neu äöü", file.readText())
        assertEquals(activity.getString(R.string.text_editor_save_success), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun backWithChangesAsksAndKeepEditingStays() {
        val activity = open(textFile("a.txt", "x".toByteArray()))
        activity.textEdit()!!.setText("y")
        idle()
        activity.onBackPressedDispatcher.onBackPressed()
        idle()
        assertEquals(activity.getString(R.string.text_editor_close_message), dialogMessage())
        latestDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertFalse(activity.isFinishing)
        assertEquals("y", activity.textEdit()!!.text.toString())
        // Up asks the same.
        activity.onSupportNavigateUp()
        idle()
        latestDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        idle()
        assertTrue(activity.isFinishing)
    }

    @Test
    fun backWithoutChangesJustCloses() {
        val activity = open(textFile("a.txt", "x".toByteArray()))
        activity.onBackPressedDispatcher.onBackPressed()
        idle()
        assertTrue(activity.isFinishing)
    }

    @Test
    fun reloadWithChangesAsksAndReadsTheFileAgain() {
        val file = textFile("a.txt", "eins".toByteArray())
        val activity = open(file)
        activity.textEdit()!!.setText("getippt")
        idle()
        file.writeText("zwei")
        activity.action(R.id.action_reload)
        assertEquals(activity.getString(R.string.text_editor_reload_message), dialogMessage())
        latestDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        waitFor("the reloaded text") { activity.textEdit()!!.text.toString() == "zwei" }
        assertEquals("a.txt", activity.title.toString())
    }

    @Test
    fun reloadWithoutChangesReadsAtOnce() {
        val file = textFile("a.txt", "eins".toByteArray())
        val activity = open(file)
        file.writeText("zwei")
        activity.action(R.id.action_reload)
        waitFor("the reloaded text") { activity.textEdit()!!.text.toString() == "zwei" }
    }

    @Test
    fun aFileThatIsNotUtf8AsksBeforeSaving() {
        // Latin-1 "Grüße": not valid UTF-8, so a save would write U+FFFD instead of the bytes on disk.
        val bytes = "Grüße".toByteArray(Charsets.ISO_8859_1)
        val file = textFile("latin.txt", bytes)
        val activity = open(file)
        activity.action(R.id.action_save)
        assertEquals(activity.getString(R.string.text_editor_lossy_save_message), dialogMessage())
        latestDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertArrayEquals(bytes, file.readBytes())

        activity.action(R.id.action_save)
        latestDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        idle()
        runStartedJobs()
        waitFor("the lossy save") { !file.readBytes().contentEquals(bytes) }
    }

    @Test
    fun choosingTheRightEncodingShowsTheTextAndSavesWithoutAsking() {
        val bytes = "Grüße".toByteArray(Charsets.ISO_8859_1)
        val file = textFile("latin.txt", bytes)
        val activity = open(file)
        val latin = activity.menu().findItem(R.id.action_encoding).subMenu!!.let { menu ->
            (0 until menu.size()).map(menu::getItem).first { it.titleCondensed == "ISO-8859-1" }
        }
        // Every encoding shares one id; the fragment reads the chosen one from the item.
        activity.supportFragmentManager.fragments.first().onOptionsItemSelected(latin)
        waitFor("the decoded text") { activity.textEdit()!!.text.toString() == "Grüße" }
        activity.textEdit()!!.setText("Grüße!")
        idle()
        activity.action(R.id.action_save)
        runStartedJobs()
        waitFor("the save") { file.readBytes().contentEquals("Grüße!".toByteArray(Charsets.ISO_8859_1)) }
    }

    @Test
    fun anUnreadableFileShowsWhyAndCannotBeSaved() {
        val activity = Intent(RuntimeEnvironment.getApplication(), TextEditorActivity::class.java).let { intent ->
            intent.extraPath = nio(File(temp.root, "gone.txt"))
            TextEditorActivity.markInternal(intent)
            launch(intent).get()
        }
        val error = { activity.findViewById<TextView>(R.id.errorText) }
        waitFor("the error") { error()?.isShown == true }
        assertTrue(error().text.toString(), error().text.contains("gone.txt"))
        assertFalse(activity.menu().findItem(R.id.action_save).isEnabled)
    }

    @Test
    fun aRecreateKeepsTheTypedText() {
        val file = textFile("a.txt", "eins".toByteArray())
        open(file).textEdit()!!.setText("getippt")
        idle()
        val controller = controllers.last()
        controller.recreate()
        val recreated = controller.get()
        waitFor("the text") { recreated.textEdit()?.text?.toString() == "getippt" }
        assertEquals("*a.txt", recreated.title.toString())
        assertEquals("eins", file.readText())
    }

    @Test
    fun aForeignFileUriIntoTheAppDataIsRefused() {
        val context = RuntimeEnvironment.getApplication()
        val private = Uri.fromFile(File(context.applicationInfo.dataDir, "shared_prefs/secret.xml"))
        val intent = Intent(Intent.ACTION_EDIT, private, context, TextEditorActivity::class.java)
        val activity = launch(intent).get()
        waitFor("the refusal") { ShadowDialog.getLatestDialog()?.isShowing == true }
        assertEquals(activity.getString(R.string.text_editor_external_refused), dialogMessage())
        assertTrue(activity.supportFragmentManager.fragments.isEmpty())
        latestDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertTrue(activity.isFinishing)
    }

    @Test
    fun aPathExtraWithoutTheTokenIsDropped() {
        val intent = Intent(RuntimeEnvironment.getApplication(), TextEditorActivity::class.java)
        intent.extraPath = nio(textFile("a.txt", "x".toByteArray()))
        val activity = launch(intent).get()
        waitFor("the refusal") { ShadowDialog.getLatestDialog()?.isShowing == true }
        assertTrue(activity.supportFragmentManager.fragments.isEmpty())
        latestDialog().cancel()
        idle()
        assertTrue(activity.isFinishing)
    }

    @Test
    fun theInternalEntryHandsTheEditorItsToken() {
        val context = RuntimeEnvironment.getApplication()
        val intent = Intent(context, TextEditorInternalActivity::class.java)
        intent.extraPath = nio(textFile("a.txt", "x".toByteArray()))
        val entry = Robolectric.buildActivity(TextEditorInternalActivity::class.java, intent).create().get()
        assertTrue(entry.isFinishing)
        val forwarded = shadowOf(entry).nextStartedActivity
        assertEquals(TextEditorActivity::class.java.name, forwarded.component!!.className)
        val activity = launch(forwarded).get()
        waitFor("the text") { activity.textEdit()?.isShown == true }
        assertEquals("x", activity.textEdit()!!.text.toString())
    }

    @Test
    fun theOwnChooserLeavesOutTheExportedEditor() {
        val context = RuntimeEnvironment.getApplication()
        val intent = Intent(Intent.ACTION_CHOOSER).withoutExportedTextEditor(context)
        @Suppress("DEPRECATION")
        val excluded = intent.getParcelableArrayExtra(Intent.EXTRA_EXCLUDE_COMPONENTS)!!
        assertEquals(TextEditorActivity::class.java.name, (excluded.single() as android.content.ComponentName).className)
    }

    companion object {
        private const val SCHEME = "nio-test"
    }
}
