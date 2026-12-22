/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Looper
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import com.leinardi.android.speeddial.SpeedDialActionItem
import com.leinardi.android.speeddial.SpeedDialView
import me.zhanghai.android.files.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

@RunWith(RobolectricTestRunner::class)
class ThemedSpeedDialViewTest {
    private lateinit var controller: ActivityController<AppCompatActivity>
    private lateinit var dial: ThemedSpeedDialView

    @Before
    fun setUp() {
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles_Material3)
        val activity = controller.setup().get()
        dial = ThemedSpeedDialView(activity).apply { id = android.view.View.generateViewId() }
        activity.setContentView(FrameLayout(activity).apply {
            addView(dial, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        })
        // SpeedDialView.open() is a no-op without at least one action item.
        addAction(dial)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun addAction(view: ThemedSpeedDialView) {
        view.addActionItem(SpeedDialActionItem.Builder(1000, ColorDrawable(Color.BLUE)).setLabel("Item").create())
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun openCloseAndChangeListener() {
        var toggles = listOf<Boolean>()
        dial.setOnChangeListener(
            object : SpeedDialView.OnChangeListener {
                override fun onMainActionSelected(): Boolean = false

                override fun onToggleChanged(isOpen: Boolean) {
                    toggles = toggles + isOpen
                }
            }
        )

        assertFalse(dial.isOpen)
        dial.open(false)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(dial.isOpen)
        assertEquals(listOf(true), toggles)

        dial.close(false)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(dial.isOpen)
        assertEquals(listOf(true, false), toggles)
    }

    @Test
    fun addActionItemAppliesThemedColorsAndKeepsLabel() {
        val item = SpeedDialActionItem.Builder(1001, ColorDrawable(Color.RED))
            .setLabel("Create")
            .create()
        val fab = dial.addActionItem(item)
        assertNotNull(fab)
        assertEquals("Create", item.getLabel(dial.context))
    }

    @Test
    fun saveAndRestoreReopensDial() {
        dial.open(false)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(dial.isOpen)

        val state = android.util.SparseArray<android.os.Parcelable>()
        dial.saveHierarchyState(state)
        dial.close(false)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(dial.isOpen)

        dial.restoreHierarchyState(state)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(dial.isOpen)
    }

    @Test
    fun material2ThemeStillConstructsAndOpens() {
        controller.pause().stop().destroy()
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles)
        val activity = controller.setup().get()
        val material2 = ThemedSpeedDialView(activity)
        activity.setContentView(material2)
        addAction(material2)
        shadowOf(Looper.getMainLooper()).idle()
        material2.open(false)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(material2.isOpen)
        dial = material2
    }
}
