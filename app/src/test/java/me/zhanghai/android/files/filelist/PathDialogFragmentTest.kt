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
import java8.nio.file.Path
import java8.nio.file.Paths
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
 * PathDialogFragment validation and onOk(Path), exercised through NavigateToPathDialogFragment.
 */
@RunWith(RobolectricTestRunner::class)
class PathDialogFragmentTest {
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

    private fun show(path: Path = Paths.get("/storage/emulated/0")): AlertDialog {
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles)
        val activity = controller.setup().get()
        val host = Host()
        activity.supportFragmentManager.beginTransaction()
            .add(android.R.id.content, host, HOST_TAG)
            .commitNow()
        NavigateToPathDialogFragment.show(path, host)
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
    fun prefillsUserFriendlyPathAndTitle() {
        val path = Paths.get("/storage/emulated/0/Download")
        val dialog = show(path)
        assertEquals(
            dialog.context.getString(R.string.file_list_navigate_to_title),
            dialog.titleText()
        )
        assertEquals(path.toUserFriendlyString(), dialog.nameEdit().text.toString())
    }

    @Test
    fun emptyAndInvalidPathsStayOpenWithErrors() {
        val dialog = show()
        val layout = dialog.nameLayout()

        dialog.nameEdit().setText("")
        dialog.clickOk()
        // Unchanged empty vs initial: initial is a real path, so empty is a change.
        assertEquals(
            dialog.context.getString(R.string.file_list_path_error_empty),
            layout.error
        )
        assertTrue(dialog.isShowing)

        dialog.nameEdit().setText("   ")
        dialog.clickOk()
        assertEquals(
            dialog.context.getString(R.string.file_list_path_error_empty),
            layout.error
        )

        dialog.nameEdit().setText("relative-only")
        dialog.clickOk()
        assertEquals(
            dialog.context.getString(R.string.file_list_path_error_invalid),
            layout.error
        )

        dialog.nameEdit().setText("has\u0000null")
        dialog.clickOk()
        assertEquals(
            dialog.context.getString(R.string.file_list_path_error_invalid),
            layout.error
        )
        assertNull(Host.navigated)
        assertTrue(dialog.isShowing)
    }

    @Test
    fun unchangedPathDismissesWithoutCallback() {
        val path = Paths.get("/storage/emulated/0/Music")
        val dialog = show(path)
        dialog.clickOk()
        assertNull(Host.navigated)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun absolutePathCallsNavigateToAndDismisses() {
        val dialog = show()
        dialog.nameEdit().setText("/storage/emulated/0/DCIM")
        dialog.clickOk()
        assertEquals(Paths.get("/storage/emulated/0/DCIM"), Host.navigated)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun fileUriPathIsAccepted() {
        val dialog = show()
        dialog.nameEdit().setText("file:///storage/emulated/0/Movies")
        dialog.clickOk()
        assertEquals(Paths.get("/storage/emulated/0/Movies"), Host.navigated)
    }

    @Test
    fun cancelDoesNotNavigate() {
        val dialog = show()
        dialog.nameEdit().setText("/storage/emulated/0/DCIM")
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        idle()
        assertNull(Host.navigated)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun recreationKeepsEditedPathAndStillNavigates() {
        show().nameEdit().setText("/storage/emulated/0/Pictures")
        controller.recreate()
        idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals("/storage/emulated/0/Pictures", dialog.nameEdit().text.toString())
        dialog.clickOk()
        assertEquals(Paths.get("/storage/emulated/0/Pictures"), Host.navigated)
        assertTrue(host().isAdded)
    }

    @Test
    fun veryLongAbsolutePathIsAccepted() {
        val longName = "d".repeat(200)
        val path = "/storage/emulated/0/$longName"
        val dialog = show()
        dialog.nameEdit().setText(path)
        dialog.clickOk()
        assertEquals(Paths.get(path), Host.navigated)
    }

    class Host : Fragment(), NavigateToPathDialogFragment.Listener {
        override fun navigateTo(path: Path) {
            navigated = path
        }

        companion object {
            var navigated: Path? = null

            fun reset() {
                navigated = null
            }
        }
    }

    companion object {
        private const val HOST_TAG = "path-dialog-host"
    }
}
