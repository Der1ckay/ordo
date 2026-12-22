/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.filelist

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import java8.nio.file.Path
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.FolderColor
import me.zhanghai.android.files.settings.FolderColors
import me.zhanghai.android.files.testing.idleMainUntil
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.putArgs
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

/** Choosing a colour for one or several folders, and which folders may be coloured at all. */
@RunWith(RobolectricTestRunner::class)
class FolderColorDialogTest {
    private lateinit var controller: ActivityController<AppCompatActivity>
    private val a = Paths.get("/storage/emulated/0/FolderColorTest/A")
    private val b = Paths.get("/storage/emulated/0/FolderColorTest/B")

    @Before
    fun setUp() {
        useRobolectricApplication()
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles_Material3)
        controller.setup()
        controller.get().supportFragmentManager.beginTransaction().add(Fragment(), "host").commitNow()
        FolderColors.set(listOf(a, b), null)
        idleMainUntil { FolderColors.get(a) == null && FolderColors.get(b) == null }
    }

    @After
    fun tearDown() {
        FolderColors.set(listOf(a, b), null)
        controller.pause().stop().destroy()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun show(vararg paths: Path): AlertDialog {
        val host = controller.get().supportFragmentManager.findFragmentByTag("host")!!
        FolderColorDialogFragment().putArgs(FolderColorDialogFragment.Args(paths.toList()))
            .show(host.childFragmentManager, "folderColor")
        idle()
        return dialog()
    }

    private fun dialog(): AlertDialog {
        val host = controller.get().supportFragmentManager.findFragmentByTag("host")!!
        return (host.childFragmentManager.findFragmentByTag("folderColor") as FolderColorDialogFragment).dialog
            as AlertDialog
    }

    private fun AlertDialog.swatch(color: FolderColor): View {
        val row = findViewById<ViewGroup>(R.id.swatches)!!
        return row.getChildAt(FolderColor.entries.indexOf(color))
    }

    @Test
    fun theDialogOffersEveryColourAndACancelButton() {
        val dialog = show(a)
        assertEquals(
            controller.get().getString(R.string.settings_folder_color_title),
            dialog.findViewById<android.widget.TextView>(androidx.appcompat.R.id.alertTitle)!!.text.toString()
        )
        assertEquals(FolderColor.entries.size, dialog.findViewById<ViewGroup>(R.id.swatches)!!.childCount)
        assertEquals(
            controller.get().getString(android.R.string.cancel),
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).text
        )
    }

    @Test
    fun aFolderWithoutAColourHasTheDefaultSelected() {
        val dialog = show(a)
        assertTrue(dialog.swatch(FolderColor.THEME).isSelected)
        assertFalse(dialog.swatch(FolderColor.RED).isSelected)
    }

    @Test
    fun pickingAColourStoresItForEveryFolderAndClosesTheDialog() {
        val dialog = show(a, b)
        dialog.swatch(FolderColor.RED).performClick()
        idleMainUntil { FolderColors.get(a) == "red" && FolderColors.get(b) == "red" }
        assertFalse(dialog.isShowing)
    }

    @Test
    fun pickingTheDefaultRemovesTheColour() {
        FolderColors.set(listOf(a), "blue")
        idleMainUntil { FolderColors.get(a) == "blue" }
        show(a).swatch(FolderColor.THEME).performClick()
        idleMainUntil { FolderColors.get(a) == null }
    }

    @Test
    fun aColourSharedByAllFoldersIsSelectedAndMixedColoursSelectNothing() {
        FolderColors.set(listOf(a, b), "green")
        idleMainUntil { FolderColors.get(a) == "green" && FolderColors.get(b) == "green" }
        var dialog = show(a, b)
        assertTrue(dialog.swatch(FolderColor.GREEN).isSelected)
        dialog.cancel()
        idle()

        FolderColors.set(listOf(b), "red")
        idleMainUntil { FolderColors.get(b) == "red" }
        dialog = show(a, b)
        assertTrue(FolderColor.entries.none { dialog.swatch(it).isSelected })
    }

    @Test
    fun cancelChangesNothing() {
        val dialog = show(a)
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        idle()
        assertFalse(dialog.isShowing)
        assertNull(FolderColors.get(a))
    }

    @Test
    fun theDialogSurvivesRotationAndStillColours() {
        show(a, b)
        controller.recreate()
        idle()
        val dialog = dialog()
        assertTrue(dialog.isShowing)
        dialog.swatch(FolderColor.PURPLE).performClick()
        idleMainUntil { FolderColors.get(a) == "purple" && FolderColors.get(b) == "purple" }
    }

    @Test
    fun theDialogFollowsAColourChangedElsewhere() {
        val dialog = show(a)
        FolderColors.set(listOf(a), "teal")
        idleMainUntil { dialog.swatch(FolderColor.TEAL).isSelected }
        assertFalse(dialog.swatch(FolderColor.THEME).isSelected)
    }

    @Test
    fun onlyLocalFoldersCanBeColoured() {
        val dir = fakeFileItem("/storage/emulated/0/Music", directory = true)
        val file = fakeFileItem("/storage/emulated/0/Music/a.mp3")
        assertTrue(dir.canSetFolderColor)
        assertFalse(file.canSetFolderColor)
    }
}
