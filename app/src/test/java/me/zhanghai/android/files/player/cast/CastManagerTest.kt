/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.player.cast

import android.content.Context
import android.os.Looper
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import java.net.ServerSocket
import me.zhanghai.android.files.R
import org.junit.After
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

/** Choosing a cast device: a TV that does not answer leaves the phone playing, and a familiar name on a new device stands out. */
@RunWith(RobolectricTestRunner::class)
class CastManagerTest {
    private val context = RuntimeEnvironment.getApplication()
    private val player = ExoPlayer.Builder(context).build()
    private val session = MediaSession.Builder(context, player).setId("cast.test").build()
    private val phases = mutableListOf<CastManager.Phase>()
    private val listener: () -> Unit = { phases += CastManager.phase }

    @Before
    fun setUp() {
        CastManager.attach(context, session)
        CastManager.addListener(listener)
    }

    @After
    fun tearDown() {
        CastManager.removeListener(listener)
        CastManager.detach()
        session.release()
        player.release()
    }

    private fun device(id: String, name: String, port: Int = 8009) = CastDevice(id, name, null, "127.0.0.1", port, true)

    @Test
    fun aDeviceThatDoesNotAnswerLeavesThePhonePlaying() {
        val port = ServerSocket(0).use { it.localPort }
        CastManager.connect(device("id-1", "Living room", port))
        assertEquals(CastManager.Phase.CONNECTING, CastManager.phase)
        assertEquals("Living room", CastManager.device?.name)
        val end = System.currentTimeMillis() + 10_000
        while (CastManager.phase != CastManager.Phase.IDLE) {
            check(System.currentTimeMillis() < end) { "timed out" }
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertEquals(listOf(CastManager.Phase.CONNECTING, CastManager.Phase.IDLE), phases)
        assertNull(CastManager.device)
        assertNull(CastManager.confirmation)
        assertTrue(session.player === player)
        assertEquals(context.getString(R.string.cast_error_connect, "Living room"), ShadowToast.getTextOfLatestToast())
        // Nothing to end: back to the phone changes nothing.
        CastManager.disconnect()
        assertEquals(2, phases.size)
    }

    @Test
    fun aKnownNameOnAnotherDeviceIsMarked() {
        context.getSharedPreferences("cast_device_pins", Context.MODE_PRIVATE).edit()
            .putString("Living room", CastDeviceAuth.record("id-1", "pin")).commit()
        assertFalse(CastManager.isUnfamiliar(device("id-1", "Living room")))
        assertTrue(CastManager.isUnfamiliar(device("id-2", "Living room")))
        assertFalse(CastManager.isUnfamiliar(device("id-3", "Kitchen")))
        CastManager.dismissConfirmation()
        assertEquals(listOf(CastManager.Phase.IDLE), phases)
    }
}
