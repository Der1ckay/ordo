/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.video

import android.content.ClipboardManager
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.util.Locale
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowMediaExtractor
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.ShadowToast
import org.robolectric.shadows.util.DataSource

/**
 * "Video info" for a card in the library: what the platform reads from the file (picture, sound, subtitles, the
 * camera's date), and the sheet that shows it, leaves unknown rows out and copies a value on a long press.
 */
@RunWith(RobolectricTestRunner::class)
class VideoInfoSheetTest {
    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var controller: ActivityController<AppCompatActivity>
    private val activity: AppCompatActivity get() = controller.get()
    private var locale: Locale = Locale.getDefault()

    @Before
    fun setUp() {
        useRobolectricApplication()
        Locale.setDefault(Locale.US)
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles)
        controller.setup()
    }

    @After
    fun tearDown() {
        Locale.setDefault(locale)
        controller.pause().stop().destroy()
    }

    private fun film(name: String): File = temp.newFile(name).apply { writeBytes(ByteArray(1000)) }

    private fun item(file: File, durationMs: Long = 10_000) =
        VideoItem(file.path, file.nameWithoutExtension, durationMs, file.length(), 0)

    private fun track(path: String, format: MediaFormat) =
        ShadowMediaExtractor.addTrack(DataSource.toDataSource(path), format, ByteArray(0))

    private fun shownTexts(): List<String> {
        val texts = mutableListOf<String>()
        fun walk(view: View) {
            if (view is TextView && view.isShown) texts += view.text.toString()
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(ShadowDialog.getLatestDialog().window!!.decorView)
        return texts
    }

    private fun row(label: String): View {
        var found: View? = null
        fun walk(view: View) {
            if (view.contentDescription?.startsWith("$label: ") == true) found = view
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(ShadowDialog.getLatestDialog().window!!.decorView)
        return found!!
    }

    @Test
    fun aFileReadsItsPictureSoundSubtitlesAndRecordingDate() {
        val file = film("Urlaub.mkv")
        track(file.path, MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_HEVC, 3840, 2160).apply {
            setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10)
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_ST2084)
        })
        track(file.path, MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 48_000, 6).apply {
            setString(MediaFormat.KEY_LANGUAGE, "de")
        })
        track(file.path, MediaFormat.createSubtitleFormat("text/vtt", "en"))
        ShadowMediaMetadataRetriever.addMetadata(
            DataSource.toDataSource(file.path), MediaMetadataRetriever.METADATA_KEY_DATE, "20261116T154320.000Z"
        )
        val info = VideoInfo.fromFile(item(file))
        assertEquals(3840, info.width)
        assertEquals(2160, info.height)
        assertEquals(30f, info.frameRate)
        assertEquals(true, info.hdr)
        assertEquals("HEVC" to true, info.videoCodec)
        assertEquals(listOf(listOf("AAC", "5.1", "48 kHz", "German")), info.audio)
        assertEquals(listOf(listOf("English")), info.subtitles)
        // The whole file's rate: 1000 bytes in 10 s.
        assertEquals(800L, info.bitrate)
        assertEquals(VideoInfo.parseMetadataDate("20261116T154320"), info.recordedMs)
        assertEquals(file.parent, info.folder)
    }

    @Test
    fun aFileThePlatformCannotReadStillHasNameSizeAndDate() {
        val file = film("kaputt.avi")
        file.setLastModified(1_700_000_000_000)
        val info = VideoInfo.fromFile(item(file))
        assertEquals(0, info.width)
        assertTrue(info.audio.isEmpty())
        assertEquals(1000L, info.size)
        assertEquals(1_700_000_000_000, info.recordedMs)
    }

    @Test
    fun theSheetShowsKnownRowsOnlyAndCopiesALongPressedValue() {
        val info = VideoInfo(
            "Urlaub", "Urlaub.mkv", 125_000, 1920, 1080, 25f, false, "H.264" to false, 8_200_000,
            listOf(listOf("AAC", "Stereo")), emptyList(), 2_000_000, "/sdcard/Movies"
        )
        activity.showVideoInfo(info, null)
        shadowOf(Looper.getMainLooper()).idle()
        val texts = shownTexts()
        for (expected in listOf(
            "Urlaub", "Urlaub.mkv", "02:05", "/sdcard/Movies", "1920 × 1080 · 25 fps", "No", "H.264", "8.2 Mbit/s",
            "AAC · Stereo", activity.getString(R.string.video_info_none)
        )) assertTrue("$expected in $texts", expected in texts)
        // No recording date known: no row for it; without a path no "All file details".
        assertFalse(activity.getString(R.string.video_info_recorded) in texts)
        assertFalse(activity.getString(R.string.video_info_all_details) in texts)

        row(activity.getString(R.string.video_info_file_name)).performLongClick()
        val clip = activity.getSystemService(ClipboardManager::class.java).primaryClip!!
        assertEquals("Urlaub.mkv", clip.getItemAt(0).text.toString())
        assertEquals(activity.getString(R.string.video_info_copied), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun theSameNameIsNotShownTwiceAndSignalPathOpensFromTheSheet() {
        var opened = false
        activity.showVideoInfo(VideoInfo("clip.mp4", "clip.mp4"), null) { opened = true }
        shadowOf(Looper.getMainLooper()).idle()
        val texts = shownTexts()
        assertFalse(activity.getString(R.string.video_info_file_name) in texts)
        val dialog = ShadowDialog.getLatestDialog()
        fun find(view: View): View? {
            if (view is TextView && view.text == activity.getString(R.string.video_info_signal_path)) return view
            if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i))?.let { return it }
            return null
        }
        var button: View? = find(dialog.window!!.decorView)
        while (button != null && !button.hasOnClickListeners()) button = button.parent as? View
        button!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(opened)
        assertFalse(dialog.isShowing)
    }
}
