/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.audio

import android.app.Activity
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.Toolbar
import com.google.android.material.textfield.TextInputLayout
import java.io.File
import java.time.Duration
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.theme.night.NightModeHelper
import org.junit.After
import org.junit.Assert.assertArrayEquals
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
 * The music tag editor on real song files: the fields it reads, the checks before a save, the preview of what changes,
 * the write itself, several songs at once, files it must not write, and a recreate with typed values.
 */
@RunWith(RobolectricTestRunner::class)
class MusicTagEditorScreenTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val controllers = mutableListOf<ActivityController<MusicTagEditorActivity>>()

    @Before
    fun setUp() {
        useRobolectricApplication()
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
    }

    @After
    fun tearDown() {
        controllers.forEach { runCatching { it.pause().stop().destroy() } }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 30_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out: $what" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            Thread.sleep(5)
        }
    }

    private fun song(name: String, extension: String = "mp3", tags: Map<TagField, String> = emptyMap()): File {
        val file = File(folder.root, "$name.$extension")
        javaClass.getResourceAsStream("/tags/song.$extension")!!.use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        if (tags.isNotEmpty()) SongTagIo.write(file, TagChanges(tags, CoverChange.Keep), File(folder.root, "backups"))
        return file
    }

    private fun launch(vararg files: File): ActivityController<MusicTagEditorActivity> {
        val intent = MusicTagEditorActivity.createIntent(RuntimeEnvironment.getApplication(), files.map { it.path })
        return Robolectric.buildActivity(MusicTagEditorActivity::class.java, intent).setup().also { controllers += it }
    }

    private fun open(vararg files: File): MusicTagEditorActivity {
        val activity = launch(*files).get()
        waitFor("the fields") { activity.field(TagField.TITLE).isEnabled || activity.notice().isShown }
        return activity
    }

    private fun MusicTagEditorActivity.field(field: TagField): TextInputLayout =
        window.decorView.findViewWithTag(field.name)

    private fun MusicTagEditorActivity.value(field: TagField) = field(field).editText!!.text.toString()

    private fun MusicTagEditorActivity.type(field: TagField, text: String) {
        field(field).editText!!.setText(text)
        idle()
    }

    private fun MusicTagEditorActivity.notice(): View = findViewById(R.id.notice)
    private fun MusicTagEditorActivity.saveItem() = findViewById<Toolbar>(R.id.toolbar).menu.findItem(R.id.actionSave)

    private fun MusicTagEditorActivity.save() {
        findViewById<Toolbar>(R.id.toolbar).menu.performIdentifierAction(R.id.actionSave, 0)
        idle()
    }

    private fun latestDialog(): AlertDialog? = ShadowDialog.getLatestDialog() as AlertDialog?

    private fun MusicTagEditorActivity.snackbarText(): String? =
        window.decorView.findViewById<TextView>(com.google.android.material.R.id.snackbar_text)?.text?.toString()

    @Test
    fun theFieldsShowTheSongsTags() {
        val file = song("a", tags = mapOf(TagField.TITLE to "Nachtfahrt", TagField.ARTIST to "Zoë", TagField.YEAR to "2026"))
        val activity = open(file)
        assertEquals("Nachtfahrt", activity.value(TagField.TITLE))
        assertEquals("Zoë", activity.value(TagField.ARTIST))
        assertEquals("2026", activity.value(TagField.YEAR))
        assertTrue(activity.saveItem().isVisible)
        assertFalse(activity.notice().isShown)
        assertTrue(activity.findViewById<TextView>(R.id.fileInfo).text.endsWith("a.mp3"))
    }

    @Test
    fun aSaveShowsWhatChangesAndWritesOnlyAfterConfirming() {
        val file = song("a", tags = mapOf(TagField.TITLE to "Alt"))
        val controller = launch(file)
        val activity = controller.get()
        waitFor("the fields") { activity.value(TagField.TITLE) == "Alt" }
        activity.type(TagField.TITLE, "Neu")
        activity.save()
        val dialog = latestDialog()!!
        val message = dialog.findViewById<TextView>(android.R.id.message)!!.text.toString()
        assertEquals("Title: Alt → Neu", message)
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        idle()
        assertEquals("Alt", SongTagIo.read(file)[TagField.TITLE])

        activity.save()
        latestDialog()!!.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        waitFor("the editor closed") { activity.isFinishing }
        assertEquals("Neu", SongTagIo.read(file)[TagField.TITLE])
        val result = shadowOf(activity)
        assertEquals(Activity.RESULT_OK, result.resultCode)
        // The caller's undo gets the file and its backup.
        assertEquals(listOf(file.path), result.resultIntent.getStringArrayListExtra(TAG_FILES))
        assertTrue(File(result.resultIntent.getStringArrayListExtra(TAG_BACKUPS)!!.single()).isFile)
    }

    @Test
    fun nothingChangedSaysSoWithoutAPreview() {
        val activity = open(song("a", tags = mapOf(TagField.TITLE to "Gleich")))
        val before = latestDialog()
        activity.save()
        assertTrue(latestDialog() === before)
        assertEquals(activity.getString(R.string.music_tag_nothing_changed), activity.snackbarText())
    }

    @Test
    fun aBadYearOrTrackIsMarkedAndNothingIsWritten() {
        val file = song("a", tags = mapOf(TagField.TITLE to "Alt"))
        val activity = open(file)
        activity.type(TagField.YEAR, "26")
        activity.type(TagField.TRACK, "9")
        activity.type(TagField.TRACK_TOTAL, "3")
        val before = latestDialog()
        activity.save()
        assertTrue(latestDialog() === before)
        assertEquals(activity.getString(R.string.music_tag_error_year), activity.field(TagField.YEAR).error)
        assertEquals(activity.getString(R.string.music_tag_error_track), activity.field(TagField.TRACK).error)
        // Typing clears the mark.
        activity.type(TagField.YEAR, "2026")
        assertNull(activity.field(TagField.YEAR).error)
    }

    @Test
    fun severalSongsShowWhereTheyDifferAndSaveToAll() {
        val first = song("a", tags = mapOf(TagField.ALBUM to "Platte", TagField.ARTIST to "Eins"))
        val second = song("b", tags = mapOf(TagField.ALBUM to "Platte", TagField.ARTIST to "Zwei"))
        val activity = open(first, second)
        assertEquals(activity.getString(R.string.music_edit_tags_all), activity.findViewById<Toolbar>(R.id.toolbar).title)
        assertEquals("Platte", activity.value(TagField.ALBUM))
        assertEquals("", activity.value(TagField.ARTIST))
        assertEquals(activity.getString(R.string.music_tag_several), activity.field(TagField.ARTIST).helperText)
        activity.type(TagField.GENRE, "Jazz")
        activity.save()
        val message = latestDialog()!!.findViewById<TextView>(android.R.id.message)!!.text.toString()
        assertTrue(message, message.startsWith(activity.getString(R.string.music_tag_preview_files, 2)))
        latestDialog()!!.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        waitFor("the editor closed") { activity.isFinishing }
        // The untouched, differing artist stays as it was in each file.
        assertEquals("Eins", SongTagIo.read(first)[TagField.ARTIST])
        assertEquals("Zwei", SongTagIo.read(second)[TagField.ARTIST])
        assertEquals("Jazz", SongTagIo.read(first)[TagField.GENRE])
        assertEquals("Jazz", SongTagIo.read(second)[TagField.GENRE])
    }

    @Test
    fun removingTheCoverIsPreviewedAndWritten() {
        val file = song("a")
        SongTagIo.write(file, TagChanges(emptyMap(), CoverChange.Set(Cover(PNG, "image/png"))), File(folder.root, "backups"))
        val activity = open(file)
        val remove = activity.findViewById<View>(R.id.removeCover)
        assertTrue(remove.isEnabled)
        remove.performClick()
        idle()
        assertFalse(remove.isEnabled)
        activity.save()
        val message = latestDialog()!!.findViewById<TextView>(android.R.id.message)!!.text.toString()
        assertEquals(activity.getString(R.string.music_tag_preview_cover_removed), message)
        latestDialog()!!.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        waitFor("the editor closed") { activity.isFinishing }
        assertNull(SongTagIo.read(file).cover)
    }

    @Test
    fun aReadOnlyFileOffersACopyAndNoSave() {
        val file = song("a", tags = mapOf(TagField.TITLE to "Fest"))
        file.setWritable(false)
        val activity = open(file)
        assertTrue(activity.notice().isShown)
        assertEquals(
            activity.getString(R.string.music_tag_readonly_storage),
            activity.findViewById<TextView>(R.id.noticeText).text.toString()
        )
        assertTrue(activity.findViewById<View>(R.id.editCopy).isShown)
        assertFalse(activity.saveItem().isVisible)
        assertFalse(activity.field(TagField.TITLE).isEnabled)
        assertEquals("Fest", activity.value(TagField.TITLE))
    }

    @Test
    fun aFormatOrdoCannotWriteIsOnlyShown() {
        val file = File(folder.root, "a.wav").apply { writeBytes(ByteArray(64)) }
        val activity = open(file)
        assertTrue(activity.notice().isShown)
        assertEquals(
            activity.getString(R.string.music_tag_readonly_format, "WAV"),
            activity.findViewById<TextView>(R.id.noticeText).text.toString()
        )
        assertFalse(activity.findViewById<View>(R.id.editCopy).isShown)
        assertFalse(activity.saveItem().isVisible)
    }

    @Test
    fun aBrokenFileSaysItCannotBeRead() {
        val file = File(folder.root, "a.mp3").apply { writeBytes(ByteArray(16)) }
        val activity = open(file)
        waitFor("the notice") { activity.notice().isShown }
        assertEquals(
            activity.getString(R.string.music_tag_read_failed),
            activity.findViewById<TextView>(R.id.noticeText).text.toString()
        )
        assertFalse(activity.field(TagField.TITLE).isEnabled)
    }

    @Test
    fun withoutFilesTheEditorCloses() {
        val activity = Robolectric.buildActivity(
            MusicTagEditorActivity::class.java,
            MusicTagEditorActivity.createIntent(RuntimeEnvironment.getApplication(), emptyList())
        ).create().get()
        assertTrue(activity.isFinishing)
    }

    @Test
    fun aRecreateKeepsTheTypedValuesAndTheCoverChoice() {
        val file = song("a", tags = mapOf(TagField.TITLE to "Alt"))
        SongTagIo.write(file, TagChanges(emptyMap(), CoverChange.Set(Cover(PNG, "image/png"))), File(folder.root, "backups"))
        val controller = launch(file)
        waitFor("the fields") { controller.get().value(TagField.TITLE) == "Alt" }
        controller.get().type(TagField.TITLE, "Getippt")
        controller.get().findViewById<View>(R.id.removeCover).performClick()
        idle()
        controller.recreate()
        val recreated = controller.get()
        waitFor("the restored fields") { recreated.value(TagField.TITLE) == "Getippt" }
        recreated.save()
        val message = latestDialog()!!.findViewById<TextView>(android.R.id.message)!!.text.toString()
        assertEquals("Title: Alt → Getippt\n" + recreated.getString(R.string.music_tag_preview_cover_removed), message)
        assertArrayEquals(PNG, SongTagIo.read(file).cover!!.data)
    }

    companion object {
        private const val TAG_FILES = "me.zhanghai.android.files.viewer.audio.extra.TAG_FILES"
        private const val TAG_BACKUPS = "me.zhanghai.android.files.viewer.audio.extra.TAG_BACKUPS"

        private val PNG = java.util.Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII="
        )
    }
}
