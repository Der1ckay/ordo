/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.audio

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.time.Duration
import me.zhanghai.android.files.R
import me.zhanghai.android.files.player.cast.CastDevice
import me.zhanghai.android.files.player.cast.CastManager
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.theme.night.NightModeHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/**
 * The "Play on a TV" sheet over a cast session the test drives: this phone and the TV in use as rows, what each says,
 * stop, the effects note, the sheet closing once the TV plays, and the question about a TV that changed identity.
 */
@RunWith(RobolectricTestRunner::class)
class CastChooserSheetTest {
    class FakeCast : CastChooserSheet.Controller {
        override var phase = CastManager.Phase.IDLE
        override var device: CastDevice? = null
        override var confirmation: CastDevice? = null
        val listeners = mutableSetOf<() -> Unit>()
        val calls = mutableListOf<String>()
        var unfamiliar = false
        override fun addListener(listener: () -> Unit) { listeners += listener }
        override fun removeListener(listener: () -> Unit) { listeners -= listener }
        override fun isUnfamiliar(target: CastDevice) = unfamiliar
        override fun dismissConfirmation() { calls += "dismiss"; confirmation = null }
        override fun connect(target: CastDevice, confirmed: Boolean) { calls += "connect ${target.name} $confirmed" }
        override fun disconnect() { calls += "disconnect" }
        fun change(phase: CastManager.Phase, device: CastDevice? = this.device) {
            this.phase = phase
            this.device = device
            listeners.toList().forEach { it() }
        }
    }

    class HostActivity : AppCompatActivity(), CastChooserSheet.Host {
        override val castController = FakeCast()
    }

    private val tv = CastDevice("id-1", "Wohnzimmer", "Chromecast", "192.168.2.50", 8009, hasVideo = true)
    private lateinit var controller: ActivityController<HostActivity>
    private val activity get() = controller.get()
    private val cast get() = activity.castController

    @Before
    fun setUp() {
        useRobolectricApplication()
        NightModeHelper.initialize(RuntimeEnvironment.getApplication())
        controller = Robolectric.buildActivity(HostActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles)
        controller.setup()
    }

    @After
    fun tearDown() {
        runCatching { controller.pause().stop().destroy() }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun open(): CastChooserSheet {
        val sheet = CastChooserSheet()
        sheet.show(activity.supportFragmentManager, CastChooserSheet.TAG)
        idle()
        return sheet
    }

    private fun CastChooserSheet.rows(): List<View> =
        requireView().findViewById<ViewGroup>(R.id.devices).let { list -> (0 until list.childCount).map(list::getChildAt) }

    private fun View.name() = findViewById<TextView>(R.id.name).text.toString()
    private fun View.summary() = findViewById<TextView>(R.id.summary).text.toString()

    @Test
    fun aloneThePhonePlaysAndTheSearchGivesUpAfterAWhile() {
        val sheet = open()
        val rows = sheet.rows()
        assertEquals(1, rows.size)
        assertEquals(activity.getString(R.string.cast_this_phone), rows[0].name())
        assertTrue(rows[0].isSelected)
        val status = sheet.requireView().findViewById<TextView>(R.id.status)
        assertEquals(activity.getString(R.string.cast_searching), status.text.toString())
        assertFalse(sheet.requireView().findViewById<View>(R.id.stop).isShown)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(9))
        assertEquals(activity.getString(R.string.cast_none_found), status.text.toString())
    }

    @Test
    fun whileCastingTheTvIsMarkedAndStopAndThePhoneEndIt() {
        cast.change(CastManager.Phase.CASTING, tv)
        val sheet = open()
        val rows = sheet.rows()
        assertEquals(listOf(activity.getString(R.string.cast_this_phone), "Wohnzimmer"), rows.map { it.name() })
        assertEquals(activity.getString(R.string.cast_playing_here), rows[1].summary())
        assertTrue(rows[1].isSelected)
        assertFalse(rows[0].isSelected)
        assertTrue(sheet.requireView().findViewById<View>(R.id.effectsNote).isShown)
        // Tapping the TV in use does nothing; the phone row and stop take the music back.
        rows[1].performClick()
        assertTrue(cast.calls.isEmpty())
        rows[0].performClick()
        sheet.requireView().findViewById<View>(R.id.stop).performClick()
        assertEquals(listOf("disconnect", "disconnect"), cast.calls)
    }

    @Test
    fun theSheetClosesOnceTheTvPlays() {
        cast.change(CastManager.Phase.CONNECTING, tv)
        val sheet = open()
        assertEquals(activity.getString(R.string.cast_connecting), sheet.rows()[1].summary())
        assertTrue(sheet.rows()[1].findViewById<View>(R.id.progress).isShown)
        cast.change(CastManager.Phase.CASTING)
        idle()
        assertFalse(sheet.isAdded)
    }

    @Test
    fun aChangedTvIsOnlyConnectedWhenTheUserSaysSo() {
        val sheet = open()
        cast.confirmation = tv
        cast.change(CastManager.Phase.IDLE)
        idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertTrue(dialog.isShowing)
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        idle()
        assertEquals(listOf("dismiss"), cast.calls)

        cast.confirmation = tv
        cast.change(CastManager.Phase.IDLE)
        idle()
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertEquals("connect Wohnzimmer true", cast.calls.last())
        assertTrue(sheet.isAdded)
    }

    @Test
    fun withoutItsOwnSessionTheSheetShowsTheMusicsCast() {
        val plain = Robolectric.buildActivity(AppCompatActivity::class.java)
        plain.get().setTheme(R.style.Theme_MaterialFiles)
        plain.setup()
        val sheet = CastChooserSheet()
        sheet.show(plain.get().supportFragmentManager, CastChooserSheet.TAG)
        idle()
        val list = sheet.requireView().findViewById<ViewGroup>(R.id.devices)
        assertEquals(CastManager.device == null, list.getChildAt(0).isSelected)
        assertEquals(
            plain.get().getString(R.string.cast_privacy),
            sheet.requireView().findViewById<TextView>(R.id.privacy).text.toString()
        )
        plain.pause().stop().destroy()
    }
}
