/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import android.content.DialogInterface
import android.os.Looper
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.google.android.material.textfield.TextInputLayout
import me.zhanghai.android.files.R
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
import org.robolectric.shadows.ShadowDialog

/**
 * FileNameDialogFragment validation and listener, exercised through CreateFileDialogFragment
 * (empty initial name, createFile callback).
 */
@RunWith(RobolectricTestRunner::class)
class FileNameDialogFragmentTest {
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

    private fun show(existing: Set<String> = emptySet()): AlertDialog {
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles)
        val activity = controller.setup().get()
        val host = Host().also { it.existingNames = existing }
        activity.supportFragmentManager.beginTransaction()
            .add(android.R.id.content, host, HOST_TAG)
            .commitNow()
        CreateFileDialogFragment.show(host)
        idle()
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun AlertDialog.nameEdit(): EditText = findViewById(R.id.nameEdit)!!

    private fun AlertDialog.nameLayout(): TextInputLayout = findViewById(R.id.nameLayout)!!

    private fun AlertDialog.titleText(): String =
        findViewById<TextView>(androidx.appcompat.R.id.alertTitle)!!.text.toString()

    private fun AlertDialog.clickOk() {
        getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()
    }

    @Test
    fun createFileTitleAndEmptyInitialName() {
        val dialog = show()
        assertEquals(
            dialog.context.getString(R.string.file_create_file_title),
            dialog.titleText()
        )
        assertEquals("", dialog.nameEdit().text.toString())
    }

    @Test
    fun emptyNameShowsErrorAndStaysOpen() {
        val dialog = show()
        dialog.clickOk()
        assertEquals(
            dialog.context.getString(R.string.file_name_error_empty),
            dialog.nameLayout().error
        )
        assertNull(Host.created)
        assertTrue(dialog.isShowing)

        dialog.nameEdit().setText("   ")
        dialog.clickOk()
        assertEquals(
            dialog.context.getString(R.string.file_name_error_empty),
            dialog.nameLayout().error
        )
    }

    @Test
    fun invalidCharsDotDotAndTooLongNamesAreRejected() {
        val dialog = show()
        val layout = dialog.nameLayout()

        dialog.nameEdit().setText("a/b")
        dialog.clickOk()
        assertEquals(dialog.context.getString(R.string.file_name_error_invalid), layout.error)

        dialog.nameEdit().setText("..")
        dialog.clickOk()
        assertEquals(dialog.context.getString(R.string.file_name_error_invalid), layout.error)

        dialog.nameEdit().setText(".")
        dialog.clickOk()
        assertEquals(dialog.context.getString(R.string.file_name_error_invalid), layout.error)

        dialog.nameEdit().setText("ä".repeat(128))
        dialog.clickOk()
        assertEquals(dialog.context.getString(R.string.file_name_error_invalid), layout.error)
        assertNull(Host.created)
        assertTrue(dialog.isShowing)
    }

    @Test
    fun duplicateNameShowsAlreadyExists() {
        val dialog = show(existing = setOf("taken.txt"))
        dialog.nameEdit().setText("taken.txt")
        dialog.clickOk()
        assertEquals(
            dialog.context.getString(R.string.file_name_error_already_exists),
            dialog.nameLayout().error
        )
        assertNull(Host.created)
        assertTrue(dialog.isShowing)
    }

    @Test
    fun validNameCallsCreateFileAndDismisses() {
        val dialog = show()
        dialog.nameEdit().setText("new.txt")
        dialog.clickOk()
        assertEquals("new.txt", Host.created)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun cancelDoesNotCreate() {
        val dialog = show()
        dialog.nameEdit().setText("new.txt")
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        idle()
        assertNull(Host.created)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun recreationKeepsTypedNameAndStillCreates() {
        show().nameEdit().setText("kept.txt")
        controller.recreate()
        idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals("kept.txt", dialog.nameEdit().text.toString())
        dialog.clickOk()
        assertEquals("kept.txt", Host.created)
        assertTrue(host().isAdded)
    }

    @Test
    fun veryLongButValidUtf8NameIsAccepted() {
        val name = "a".repeat(255)
        val dialog = show()
        dialog.nameEdit().setText(name)
        dialog.clickOk()
        assertEquals(name, Host.created)
    }

    class Host : Fragment(), CreateFileDialogFragment.Listener {
        var existingNames: Set<String> = emptySet()

        override fun hasFileWithName(name: String): Boolean = name in existingNames

        override fun createFile(name: String) {
            created = name
        }

        companion object {
            var created: String? = null

            fun reset() {
                created = null
            }
        }
    }

    companion object {
        private const val HOST_TAG = "file-name-host"
    }
}
