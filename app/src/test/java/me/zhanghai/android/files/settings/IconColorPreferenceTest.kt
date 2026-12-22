/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.preference.PreferenceViewHolder
import me.zhanghai.android.files.R
import me.zhanghai.android.files.launcher.IconAliases
import me.zhanghai.android.files.launcher.IconColor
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
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class IconColorPreferenceTest {
    private lateinit var controller: ActivityController<SettingsActivity>

    @Before
    fun setUp() {
        useRobolectricApplication()
        Settings.MOTION.putValue("off")
        controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
    }

    private fun bind(preference: IconColorPreference): View {
        val root = LayoutInflater.from(controller.get()).inflate(
            R.layout.icon_color_preference, FrameLayout(controller.get()), false
        )
        preference.onBindViewHolder(PreferenceViewHolder.createInstanceForTests(root))
        return root
    }

    private fun targets(root: View): List<View> {
        val grid = root.findViewById<LinearLayout>(R.id.swatches)
        return (0 until grid.childCount).flatMap { rowIndex ->
            val row = grid.getChildAt(rowIndex) as LinearLayout
            (0 until row.childCount).map(row::getChildAt)
        }
    }

    @Test
    fun showsAllColorsSelectedNameAndOffHint() {
        val preference = IconColorPreference(controller.get(), IconAliases.HOME) { true }.apply {
            title = "Ordo"
            show(IconColor.GREEN, iconOn = false, pending = false)
        }
        val root = bind(preference)
        val targets = targets(root)

        assertEquals(IconColor.entries.size, targets.size)
        assertEquals(1, targets.count { it.isSelected })
        assertTrue(targets[IconColor.GREEN.ordinal].isSelected)
        assertEquals(
            controller.get().getString(IconColor.GREEN.labelRes),
            root.findViewById<TextView>(R.id.color_name).text.toString()
        )
        val hint = root.findViewById<TextView>(android.R.id.summary)
        assertEquals(View.VISIBLE, hint.visibility)
        assertEquals(controller.get().getString(R.string.launcher_color_off_summary), hint.text.toString())
        assertTrue(targets.all { it.contentDescription.toString().isNotBlank() })
    }

    @Test
    fun acceptedChoiceUpdatesSelectionAndNameWhileRejectedChoiceDoesNothing() {
        val requested = mutableListOf<IconColor>()
        var accept = false
        val preference = IconColorPreference(controller.get(), IconAliases.HOME) {
            requested += it
            accept
        }.apply {
            title = "Ordo"
            show(IconColor.BLUE, iconOn = true, pending = true)
        }
        val root = bind(preference)
        val targets = targets(root)
        val hint = root.findViewById<TextView>(android.R.id.summary)
        assertEquals(controller.get().getString(R.string.launcher_color_pending_summary), hint.text.toString())

        targets[IconColor.RED.ordinal].performClick()
        assertEquals(listOf(IconColor.RED), requested)
        assertTrue(targets[IconColor.BLUE.ordinal].isSelected)
        assertFalse(targets[IconColor.RED.ordinal].isSelected)

        accept = true
        targets[IconColor.RED.ordinal].performClick()
        assertEquals(listOf(IconColor.RED, IconColor.RED), requested)
        assertFalse(targets[IconColor.BLUE.ordinal].isSelected)
        assertTrue(targets[IconColor.RED.ordinal].isSelected)
        assertEquals(
            controller.get().getString(IconColor.RED.labelRes),
            root.findViewById<TextView>(R.id.color_name).text.toString()
        )
        assertEquals(View.GONE, hint.visibility)

        targets[IconColor.RED.ordinal].performClick()
        assertEquals(2, requested.size)
    }

    @Test
    fun phoneUsesTwoRowsAndDoesNotAddTabletCard() {
        val preference = IconColorPreference(controller.get(), IconAliases.HOME) { true }.apply { title = "Ordo" }
        val root = bind(preference)

        assertEquals(2, root.findViewById<LinearLayout>(R.id.swatches).childCount)
        assertNull(root.background)
    }

    @Test
    @Config(qualifiers = "w600dp")
    fun tabletUsesOneSwatchRowAndAddsASectionCard() {
        val preference = IconColorPreference(controller.get(), IconAliases.HOME) { true }.apply { title = "Ordo" }
        val root = bind(preference)

        assertEquals(1, root.findViewById<LinearLayout>(R.id.swatches).childCount)
        assertTrue(root.background != null)
    }
}
