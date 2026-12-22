/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.player.headphones

import android.os.Bundle
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import me.zhanghai.android.files.R
import me.zhanghai.android.files.databinding.KlangSwitchRowBinding
import me.zhanghai.android.files.player.AudioSettings
import me.zhanghai.android.files.testing.useRobolectricApplication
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

/** The headphone pack: its entry row says what is on, its sheet switches surround, quiet sound and the correction. */
@RunWith(RobolectricTestRunner::class)
class HeadphonesSheetTest {
    class Host : Fragment(), HeadphonesHost {
        var settings = AudioSettings()
        var bypassed = false
        lateinit var entry: KlangSwitchRowBinding
        override val headphoneSettings get() = settings
        override val stagesBypassed get() = bypassed

        override fun updateHeadphoneSettings(transform: AudioSettings.() -> AudioSettings) {
            settings = settings.transform()
        }

        override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
            entry = KlangSwitchRowBinding.inflate(inflater, container, false)
            return LinearLayout(requireContext()).apply { addView(entry.root) }
        }
    }

    private lateinit var controller: ActivityController<AppCompatActivity>
    private lateinit var host: Host

    @Before
    fun setUp() {
        useRobolectricApplication()
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles_Material3)
        controller.setup()
        host = Host()
        controller.get().supportFragmentManager.beginTransaction().add(android.R.id.content, host, "host").commitNow()
        HeadphonesSheet.bindEntry(host.entry, host)
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun open(): View {
        host.entry.root.performClick()
        idle()
        // A second tap does not stack a second sheet.
        host.entry.root.performClick()
        idle()
        val sheets = host.childFragmentManager.fragments.filterIsInstance<HeadphonesSheet>()
        assertEquals(1, sheets.size)
        return sheets.single().requireView()
    }

    private fun View.switchIn(row: Int) = findViewById<View>(row).findViewById<CompoundButton>(R.id.toggle)

    private fun View.search(query: String) {
        findViewById<EditText>(R.id.correctionSearch).setText(query)
        idle()
    }

    private fun View.text(id: Int) = findViewById<TextView>(id).text.toString()

    private fun string(id: Int, vararg args: Any) = controller.get().getString(id, *args)

    @Test
    fun theEntrySaysWhatIsOn() {
        assertEquals(string(R.string.headphones_entry_summary), host.entry.summary.text.toString())
        val settings = AudioSettings(binauralEnabled = true, quietFullEnabled = true, headphoneEq = "Sennheiser HD 600")
        HeadphonesSheet.renderEntry(host.entry, settings, quietBassDb = 5.6f)
        val summary = host.entry.summary.text.toString()
        assertTrue(summary, summary.contains(string(R.string.headphones_virtual_surround)))
        assertTrue(summary, summary.contains(string(R.string.audio_sound_quiet_value, 6)))
        assertTrue(summary, summary.contains(string(R.string.headphones_correction_state, "Sennheiser HD 600")))
        assertTrue(host.entry.root.contentDescription.contains(string(R.string.headphones_open)))
    }

    @Test
    fun theSheetSwitchesSurroundAndQuietSound() {
        val sheet = open()
        sheet.switchIn(R.id.surroundRow).performClick()
        assertTrue(host.settings.binauralEnabled)
        // The whole row is the target, not only the switch.
        sheet.findViewById<View>(R.id.quietRow).performClick()
        assertTrue(host.settings.quietFullEnabled)
        sheet.findViewById<View>(R.id.calibrationLouder).performClick()
        assertEquals(AudioSettings.QUIET_CALIBRATION_STEP_DB, host.settings.quietCalibrationDb)
        sheet.findViewById<View>(R.id.calibrationQuieter).performClick()
        assertEquals(-AudioSettings.QUIET_CALIBRATION_STEP_DB, host.settings.quietCalibrationDb)
        sheet.findViewById<View>(R.id.calibrationNormal).performClick()
        assertEquals(0, host.settings.quietCalibrationDb)
        sheet.switchIn(R.id.surroundRow).performClick()
        assertFalse(host.settings.binauralEnabled)
    }

    @Test
    fun aHeadphoneModelIsFoundAndChosen() {
        val sheet = open()
        assertEquals(string(R.string.headphones_correction_count, AutoEqPresets.all.size), sheet.text(R.id.correctionCount))
        val results = sheet.findViewById<ViewGroup>(R.id.correctionResults)
        assertEquals(0, results.childCount)

        sheet.search("hd600")
        assertEquals(1, results.childCount)
        results.getChildAt(0).performClick()
        assertEquals("Sennheiser HD 600", host.settings.headphoneEq)
        assertEquals(string(R.string.headphones_correction_state, "Sennheiser HD 600"), sheet.text(R.id.correctionState))
        assertTrue(results.getChildAt(0).isSelected)
        assertTrue(sheet.findViewById<View>(R.id.correctionOff).visibility == View.VISIBLE)

        sheet.search("zzzz no such model")
        assertEquals(string(R.string.headphones_correction_none), sheet.text(R.id.correctionCount))
        sheet.search("e")
        assertEquals(30, results.childCount)
        val matches = AutoEqPresets.search("e").size
        assertEquals(string(R.string.headphones_correction_more, 30, matches), sheet.text(R.id.correctionCount))

        sheet.findViewById<View>(R.id.correctionOff).performClick()
        assertEquals("", host.settings.headphoneEq)
        assertEquals(string(R.string.headphones_correction_summary), sheet.text(R.id.correctionState))
    }

    @Test
    fun aBitPerfectSongDimsThePack() {
        val sheet = open()
        host.bypassed = true
        host.childFragmentManager.fragments.filterIsInstance<HeadphonesSheet>().single().refresh()
        assertTrue(sheet.findViewById<View>(R.id.bypassNote).visibility == View.VISIBLE)
        assertFalse(sheet.switchIn(R.id.surroundRow).isEnabled)
        assertEquals(0.6f, sheet.findViewById<View>(R.id.correctionCard).alpha, 0f)
    }

    @Test
    fun withoutASoundSheetBehindItTheSheetCloses() {
        HeadphonesSheet().show(controller.get().supportFragmentManager, "orphan")
        idle()
        assertNull(controller.get().supportFragmentManager.findFragmentByTag("orphan"))
    }
}
