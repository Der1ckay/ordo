/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import android.content.DialogInterface
import android.os.Bundle
import android.os.Looper
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.show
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
import org.robolectric.shadows.ShadowDialog

/**
 * NameDialogFragment alone: initial text, trim, unchanged-name dismiss, OK/cancel, recreation.
 * File-name rules are covered by FileNameDialogFragmentTest.
 */
@RunWith(RobolectricTestRunner::class)
class NameDialogFragmentTest {
    private lateinit var controller: ActivityController<AppCompatActivity>

    @Before
    fun setUp() {
        useRobolectricApplication()
        Host.reset()
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) {
            controller.pause().stop().destroy()
        }
        Host.reset()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun host(): Host =
        controller.get().supportFragmentManager.findFragmentByTag(HOST_TAG) as Host

    private fun show(initial: String? = "initial.txt"): AlertDialog {
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles)
        val activity = controller.setup().get()
        val host = Host()
        activity.supportFragmentManager.beginTransaction()
            .add(android.R.id.content, host, HOST_TAG)
            .commitNow()
        TestNameDialogFragment().apply {
            arguments = Bundle().apply {
                if (initial != null) putString(ARG_INITIAL, initial)
            }
        }.show(host)
        idle()
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun AlertDialog.nameEdit(): EditText = findViewById(R.id.nameEdit)!!

    private fun AlertDialog.titleText(): String =
        findViewById<TextView>(androidx.appcompat.R.id.alertTitle)!!.text.toString()

    private fun AlertDialog.clickOk() {
        getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()
    }

    @Test
    fun showsTitleInitialNameAndFullSelection() {
        val dialog = show("report.md")
        assertEquals(
            dialog.context.getString(R.string.file_create_file_title),
            dialog.titleText()
        )
        val edit = dialog.nameEdit()
        assertEquals("report.md", edit.text.toString())
        assertEquals(0, edit.selectionStart)
        assertEquals("report.md".length, edit.selectionEnd)
    }

    @Test
    fun nullInitialNameLeavesTheFieldEmpty() {
        val dialog = show(initial = null)
        assertEquals("", dialog.nameEdit().text.toString())
    }

    @Test
    fun unchangedNameDismissesWithoutCallback() {
        val dialog = show("same.txt")
        dialog.clickOk()
        assertNull(Host.okName)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun trimsBeforeCallingOnOk() {
        val dialog = show("same.txt")
        dialog.nameEdit().setText("  trimmed.txt  ")
        dialog.clickOk()
        assertEquals("trimmed.txt", Host.okName)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun cancelDoesNotCallOnOk() {
        val dialog = show("same.txt")
        dialog.nameEdit().setText("other.txt")
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        idle()
        assertNull(Host.okName)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun recreationKeepsEditedNameAndStillConfirms() {
        show("same.txt").nameEdit().setText("kept.txt")
        controller.recreate()
        idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals("kept.txt", dialog.nameEdit().text.toString())
        dialog.clickOk()
        assertEquals("kept.txt", Host.okName)
        assertTrue(host().isAdded)
    }

    class Host : Fragment(), NameDialogFragment.Listener {
        companion object {
            var okName: String? = null

            fun reset() {
                okName = null
            }
        }
    }

    class TestNameDialogFragment : NameDialogFragment() {
        override val titleRes: Int = R.string.file_create_file_title

        override val initialName: String?
            get() = arguments?.getString(ARG_INITIAL)

        override fun onOk(name: String) {
            Host.okName = name
        }
    }

    companion object {
        private const val HOST_TAG = "name-dialog-host"
        private const val ARG_INITIAL = "initial"
    }
}
