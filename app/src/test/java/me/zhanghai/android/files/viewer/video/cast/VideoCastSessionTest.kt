/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.video.cast

import android.content.Context
import android.os.Looper
import android.widget.FrameLayout
import android.widget.ImageButton
import java.net.ServerSocket
import me.zhanghai.android.files.R
import me.zhanghai.android.files.player.cast.CastDevice
import me.zhanghai.android.files.player.cast.CastDeviceAuth
import me.zhanghai.android.files.player.cast.CastManager
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast

/**
 * Casting a film when the TV cannot take it: the phone pauses while it tries, then plays on where it was and says why
 * (no screen, a format TVs do not play, a TV that does not answer). Also the TVs marked as changed.
 */
@RunWith(RobolectricTestRunner::class)
class VideoCastSessionTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val events = mutableListOf<String>()
    private val phases = mutableListOf<CastManager.Phase>()
    private var media: VideoCastSession.Media? =
        VideoCastSession.Media("file:///sdcard/Movies/Urlaub.mp4", "Urlaub", 42_000, playWhenReady = true)
    private lateinit var session: VideoCastSession

    @Before
    fun setUp() {
        useRobolectricApplication()
        context.setTheme(R.style.Theme_MaterialFiles)
        session = VideoCastSession(
            FrameLayout(context), ImageButton(context), ImageButton(context), { 10_000L },
            object : VideoCastSession.Host {
                override fun castMedia() = media
                override fun onCastStarted() { events += "started" }
                override fun onCastEnded(positionMs: Long?) { events += "ended $positionMs" }
                override fun onCastFailed(play: Boolean) { events += "failed $play" }
            }
        )
        session.addListener { phases += session.phase }
    }

    private fun tv(name: String = "Wohnzimmer", port: Int = 8009, hasVideo: Boolean = true) =
        CastDevice("id-1", name, null, "127.0.0.1", port, hasVideo)

    private fun untilIdle() {
        val end = System.currentTimeMillis() + 10_000
        while (session.phase != CastManager.Phase.IDLE) {
            check(System.currentTimeMillis() < end) { "timed out" }
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun aTvThatDoesNotAnswerLeavesTheFilmPlayingHere() {
        val port = ServerSocket(0).use { it.localPort }
        session.connect(tv(port = port), confirmed = false)
        assertEquals(CastManager.Phase.CONNECTING, session.phase)
        assertEquals("Wohnzimmer", session.device?.name)
        assertEquals(listOf("started"), events)
        untilIdle()
        assertEquals(listOf("started", "failed true"), events)
        assertEquals(listOf(CastManager.Phase.CONNECTING, CastManager.Phase.IDLE), phases)
        assertNull(session.device)
        assertFalse(session.isCasting)
        assertEquals(
            context.getString(R.string.video_cast_continues_here, context.getString(R.string.cast_error_connect, "Wohnzimmer")),
            ShadowToast.getTextOfLatestToast()
        )
        // Nothing to end now.
        session.disconnect()
        assertEquals(2, phases.size)
    }

    @Test
    fun aFormatTvsDoNotPlayIsNamedBeforeAnythingConnects() {
        media = VideoCastSession.Media("file:///sdcard/Movies/Alt.avi", "Alt", 0, playWhenReady = false)
        session.connect(tv(), confirmed = false)
        untilIdle()
        assertEquals(listOf("started", "failed false"), events)
        assertEquals(
            context.getString(
                R.string.video_cast_continues_here, context.getString(R.string.video_cast_format_unsupported, "AVI")
            ),
            ShadowToast.getTextOfLatestToast()
        )
    }

    @Test
    fun aSpeakerHasNoScreen() {
        session.connect(tv(name = "Küche", hasVideo = false), confirmed = false)
        assertEquals(CastManager.Phase.IDLE, session.phase)
        assertTrue(events.isEmpty())
        assertEquals(context.getString(R.string.video_cast_no_screen, "Küche"), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun withoutAFilmNothingHappens() {
        media = null
        session.connect(tv(), confirmed = false)
        assertEquals(CastManager.Phase.IDLE, session.phase)
        assertTrue(events.isEmpty())
        assertTrue(phases.isEmpty())
        // Volume keys stay with the phone while nothing is cast.
        assertFalse(session.onVolumeKey(up = true))
        session.release()
        assertTrue(events.isEmpty())
    }

    @Test
    fun aKnownNameOnAnotherDeviceIsMarkedAndTheQuestionCanBeDismissed() {
        context.getSharedPreferences("cast_device_pins", Context.MODE_PRIVATE).edit()
            .putString("Wohnzimmer", CastDeviceAuth.record("id-1", "pin")).commit()
        assertFalse(session.isUnfamiliar(CastDevice("id-1", "Wohnzimmer", null, "h", 1, true)))
        assertTrue(session.isUnfamiliar(CastDevice("id-2", "Wohnzimmer", null, "h", 1, true)))
        assertFalse(session.isUnfamiliar(CastDevice("id-3", "Küche", null, "h", 1, true)))
        session.dismissConfirmation()
        assertNull(session.confirmation)
        assertEquals(listOf(CastManager.Phase.IDLE), phases)
        assertEquals(R.string.video_cast_privacy, session.privacyText)
        assertFalse(session.showsEffectsNote)
    }
}
