/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.video.picture

import android.content.Intent
import android.media.AudioFormat
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.ui.PlayerView
import java.io.File
import java.time.Duration
import java.util.Locale
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.AppPrivateStorage
import me.zhanghai.android.files.player.AudioSettings
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.theme.night.NightModeHelper
import me.zhanghai.android.files.viewer.video.VideoPlayerActivity
import me.zhanghai.android.files.viewer.video.sound.VideoSoundMath
import me.zhanghai.android.files.viewer.video.sound.VideoSoundSettings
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
import org.robolectric.shadows.ShadowDialog

/**
 * The "Signal path" sheet of the video player on its real ExoPlayer: what the decoders and formats the player reports
 * become in plain words (picture, sound), and the measurements that start, count and share as CSV. Robolectric has no
 * decoders, so the formats come through the same AnalyticsListener calls Media3 makes.
 */
@RunWith(RobolectricTestRunner::class)
class VideoSignalPathTest {
    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var controller: ActivityController<VideoPlayerActivity>
    private val activity: VideoPlayerActivity get() = controller.get()
    private lateinit var picture: VideoPicture
    private lateinit var player: ExoPlayer
    private var locale: Locale = Locale.getDefault()

    @Before
    fun setUp() {
        useRobolectricApplication()
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
        Locale.setDefault(Locale.US)
        val film = Paths.get(temp.newFile("Urlaub.mp4").path)
        val intent = Intent(RuntimeEnvironment.getApplication(), VideoPlayerActivity::class.java)
        VideoPlayerActivity.putExtras(intent, listOf(film), 0)
        controller = Robolectric.buildActivity(VideoPlayerActivity::class.java, intent).setup()
        waitFor("the player") { activity.findViewById<PlayerView>(R.id.playerView).player != null }
        player = activity.findViewById<PlayerView>(R.id.playerView).player as ExoPlayer
        picture = VideoPlayerActivity::class.java.getDeclaredField("picture").apply { isAccessible = true }
            .get(activity) as VideoPicture
        // Robolectric leaves the activity's context without its display (a device's has one): Activity.getDisplay
        // would throw.
        var base: android.content.Context = activity
        while (base is android.content.ContextWrapper) base = base.baseContext
        val displayType = base.javaClass.getDeclaredField("CONTEXT_TYPE_DISPLAY_CONTEXT").apply { isAccessible = true }
            .getInt(null)
        base.javaClass.getDeclaredField("mContextType").apply { isAccessible = true }.setInt(base, displayType)
    }

    @After
    fun tearDown() {
        Locale.setDefault(locale)
        ShadowDialog.getLatestDialog()?.dismiss()
        runCatching { controller.pause().stop().destroy() }
    }

    private fun idleFor(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out: $what" }
            idleFor(20)
            Thread.sleep(5)
        }
    }

    private fun eventTime(timeline: Timeline = Timeline.EMPTY) =
        AnalyticsListener.EventTime(0, timeline, 0, null, 0, timeline, 0, null, 0, 0)

    private fun video(transfer: Int = C.COLOR_TRANSFER_SDR) {
        picture.onVideoInputFormatChanged(eventTime(), Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264).setWidth(1920).setHeight(1080).setFrameRate(30f)
            .setColorInfo(ColorInfo.Builder().setColorTransfer(transfer).build())
            .build(), null)
        picture.onVideoDecoderInitialized(eventTime(), "OMX.qcom.video.decoder.avc", 0, 0)
    }

    private fun sound(encoding: Int = C.ENCODING_PCM_16BIT, mimeType: String = MimeTypes.AUDIO_AAC) {
        picture.onAudioInputFormatChanged(eventTime(), Format.Builder()
            .setSampleMimeType(mimeType).setChannelCount(6).setSampleRate(48_000).build(), null)
        picture.onAudioDecoderInitialized(eventTime(), "c2.android.aac.decoder", 0, 0)
        picture.onAudioTrackInitialized(
            eventTime(), AudioSink.AudioTrackConfig(encoding, 48_000, AudioFormat.CHANNEL_OUT_5POINT1, false, false, 0)
        )
    }

    private fun open() {
        picture.showSignalPath()
        idleFor(10)
    }

    private fun sheet(): View = ShadowDialog.getLatestDialog().window!!.decorView

    /** The shown rows' values for [label] ("Label: value" for TalkBack), the picture's before the sound's. */
    private fun values(label: Int): List<String> {
        val prefix = "${activity.getString(label)}: "
        val found = mutableListOf<String>()
        fun walk(view: View) {
            val description = view.contentDescription?.toString()
            if (view.isShown && description != null && description.startsWith(prefix)) {
                found += description.removePrefix(prefix)
            }
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(sheet())
        return found
    }

    private fun view(predicate: (View) -> Boolean): View? {
        fun walk(view: View): View? {
            if (predicate(view)) return view
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))?.let { return it }
            return null
        }
        return walk(sheet())
    }

    private fun meterHeader(): View =
        view { it.contentDescription?.startsWith(activity.getString(R.string.video_meter_title) + ": ") == true }!!

    @Test
    fun beforeAnyFrameThePictureWaits() {
        open()
        assertEquals(listOf(activity.getString(R.string.video_signal_waiting)), values(R.string.video_signal_decoder))
        // No sound format yet: its rows stay hidden.
        assertEquals(emptyList<String>(), values(R.string.video_signal_sample_rate))
    }

    @Test
    fun aHardwareDecodedSdrFilmAndItsSoundInPlainWords() {
        video()
        sound()
        open()
        assertEquals(
            listOf("Hardware · OMX.qcom.video.decoder.avc", "Software, uses more battery · c2.android.aac.decoder"),
            values(R.string.video_signal_decoder)
        )
        assertEquals(listOf("H.264", "AAC · 5.1 · 48 kHz"), values(R.string.video_signal_codec))
        assertTrue(values(R.string.video_signal_resolution).single().startsWith("1920 × 1080"))
        assertEquals(listOf("No (SDR)"), values(R.string.video_signal_hdr))
        assertTrue(values(R.string.video_signal_frame_rate).single().startsWith("30 fps · screen 60 Hz"))
        assertTrue(values(R.string.video_signal_sample_rate).single().startsWith("48 kHz"))
        assertEquals("Untouched", values(R.string.video_signal_result).first())
    }

    @Test
    fun hdrOnAnSdrScreenIsSaidToBeConverted() {
        video(C.COLOR_TRANSFER_ST2084)
        open()
        assertEquals(
            listOf("HDR10, Android converts it to SDR for this screen (tone mapping)"),
            values(R.string.video_signal_hdr)
        )
        assertEquals(listOf("Changed: HDR converted to SDR"), values(R.string.video_signal_result))
    }

    @Test
    fun aPassedThroughStreamIsNotDecodedHere() {
        video()
        sound(C.ENCODING_AC3, MimeTypes.AUDIO_AC3)
        open()
        assertEquals(activity.getString(R.string.video_signal_passthrough), values(R.string.video_signal_decoder)[1])
    }

    @Test
    fun aFasterSpeedShowsAsASoundStage() {
        video()
        sound()
        player.setPlaybackSpeed(1.5f)
        idleFor(10)
        open()
        assertTrue(values(R.string.video_signal_sound_stages).single().contains("Speed 1.5×, pitch kept"))
        assertTrue(values(R.string.video_signal_result).last().contains("speed"))
    }

    @Test
    fun theSoundEnginesStagesShowInSignalOrder() {
        val engine = activity.videoSound!!
        engine.update(VideoSoundSettings(
            klang = AudioSettings(
                mono = true, equalizerEnabled = true, bassBoostEnabled = true, balance = 20, normalizationEnabled = true
            ),
            dialogLevel = VideoSoundMath.DIALOG_LIGHT, nightMode = true
        ))
        // In 50 ms steps.
        engine.setDelay(120)
        assertEquals(100, engine.delayMs)
        val stages = listOf(
            "Mono audio", "Clear dialogue", "Night mode", "Equalizer", "Bass boost", "Balance", "Even out volume",
            "Sound 100 ms later"
        )
        assertEquals(stages, engine.signalStages())
        video()
        sound()
        open()
        assertEquals(listOf(stages.joinToString(", ")), values(R.string.video_signal_sound_stages))
        assertTrue(values(R.string.video_signal_result).last().contains("sound stages"))
        ShadowDialog.getLatestDialog().dismiss()

        var understood: Boolean? = null
        engine.onUnderstandBetter = { understood = it }
        engine.setUnderstandBetter(true)
        assertTrue(engine.understandBetter)
        assertEquals(true, understood)
        engine.setUnderstandBetter(false)
        assertFalse(engine.understandBetter)
        assertEquals(false, understood)
        engine.setDelay(-60)
        assertEquals(
            listOf("Mono audio", "Equalizer", "Bass boost", "Balance", "Even out volume", "Sound 50 ms earlier"),
            engine.signalStages()
        )
    }

    @Test
    fun theMeasurementsStartCountUnderrunsShareAndStop() {
        video()
        sound()
        open()
        assertEquals(activity.getString(R.string.video_meter_off), meterHeader().contentDescription.toString()
            .substringAfter(": "))
        assertFalse(view { it is TextView && it.text == activity.getString(R.string.video_meter_share) }!!.isShown)

        meterHeader().performClick()
        idleFor(10)
        assertEquals(activity.getString(R.string.video_meter_on), meterHeader().contentDescription.toString()
            .substringAfter(": "))
        assertEquals(listOf(activity.getString(R.string.video_meter_timer_none)), values(R.string.video_meter_timer))
        assertEquals(listOf(activity.getString(R.string.video_meter_audio_idle)), values(R.string.video_meter_audio))

        picture.onAudioUnderrun(eventTime(), 0, 0, 0)
        picture.onAudioUnderrun(eventTime(), 0, 0, 0)
        // The sheet refreshes every two seconds; the meter writes a row every second.
        idleFor(VideoPicture.SIGNAL_REFRESH_MS + 100)
        assertEquals(listOf("2"), values(R.string.video_meter_underruns))

        val share = view { it is TextView && it.text == activity.getString(R.string.video_meter_share) }!!
        assertTrue(share.isShown)
        share.performClick()
        val chooser = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val csv = File(activity.cacheDir, AppPrivateStorage.SHARED_CSV_FILE).readLines()
        assertEquals(PictureMeter.HEADER, csv.first())
        assertTrue("rows: $csv", csv.size >= 2)

        meterHeader().performClick()
        idleFor(10)
        assertEquals(activity.getString(R.string.video_meter_off), meterHeader().contentDescription.toString()
            .substringAfter(": "))
        assertEquals(emptyList<String>(), values(R.string.video_meter_underruns))
    }

    @Test
    fun aFilmFfmpegDecodesThatDropsFramesGetsOneCalmNotice() {
        VideoPicture::class.java.getDeclaredField("softwareNoticeShown").apply { isAccessible = true }.set(null, false)
        waitFor("the film in the timeline") { !player.currentTimeline.isEmpty }
        picture.onVideoInputFormatChanged(eventTime(), Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H265).setWidth(1280).setHeight(720).build(), null)
        picture.onVideoDecoderInitialized(eventTime(player.currentTimeline), "ffmpegVideoDecoder", 0, 0)
        picture.onDroppedVideoFrames(eventTime(), 60, 1_000)
        idleFor(10)
        val notice = activity.findViewById<TextView>(R.id.notice)
        assertEquals(activity.getString(R.string.video_software_slow_notice), notice.text.toString())
        assertTrue(notice.isShown)
        // Once per process: more drops say nothing new.
        notice.text = ""
        picture.onDroppedVideoFrames(eventTime(), 60, 1_000)
        idleFor(10)
        assertEquals("", notice.text.toString())
        open()
        assertEquals(
            listOf(activity.getString(R.string.video_signal_ffmpeg_format, "ffmpegVideoDecoder")),
            values(R.string.video_signal_decoder)
        )
    }
}
