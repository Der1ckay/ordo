/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.view.ContextThemeWrapper
import com.google.android.material.button.MaterialButton
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ActionRowFitBehaviorTest {
    private val context
        get() = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MaterialFiles)

    @Test
    fun wideRowKeepsIconsAndGivesVisibleButtonsEqualWeight() {
        val row = LinearLayout(context).apply {
            setPadding(10, 0, 10, 0)
            layout(0, 0, 2000, 100)
        }
        val icons = listOf(ColorDrawable(Color.RED), ColorDrawable(Color.BLUE))
        val buttons = listOf(button(row, "Open"), button(row, "A very long action"))

        fitActionRow(row, buttons, icons)

        assertEquals(LinearLayout.HORIZONTAL, row.orientation)
        buttons.forEachIndexed { index, button ->
            val params = button.layoutParams as LinearLayout.LayoutParams
            assertEquals(0, params.width)
            assertEquals(1f, params.weight)
            assertSame(icons[index], button.icon)
            assertEquals(0, params.topMargin)
        }
        assertEquals(0, (buttons.last().layoutParams as LinearLayout.LayoutParams).marginEnd)
    }

    @Test
    fun narrowRowStacksVisibleButtonsAndRestoresIcons() {
        val row = LinearLayout(context).apply { layout(0, 0, 1, 100) }
        val icons = listOf(ColorDrawable(Color.RED), ColorDrawable(Color.GREEN), ColorDrawable(Color.BLUE))
        val first = button(row, "First")
        val gone = button(row, "Hidden").apply { visibility = View.GONE }
        val last = button(row, "Last")

        fitActionRow(row, listOf(first, gone, last), icons)

        assertEquals(LinearLayout.VERTICAL, row.orientation)
        assertSame(icons[0], first.icon)
        assertSame(icons[2], last.icon)
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, (first.layoutParams as LinearLayout.LayoutParams).width)
        assertEquals(0, (first.layoutParams as LinearLayout.LayoutParams).topMargin)
        assertEquals(row.resources.getDimensionPixelSize(R.dimen.phi_8),
            (last.layoutParams as LinearLayout.LayoutParams).topMargin)
    }

    @Test
    fun mediumRowDropsIconsBeforeStackingAndEmptyRowIsUntouched() {
        val row = LinearLayout(context).apply { layout(0, 0, 240, 100) }
        val buttons = listOf(button(row, "I"), button(row, "I"))
        val icons = listOf(ColorDrawable(Color.RED), ColorDrawable(Color.BLUE))
        buttons.forEach {
            it.setPadding(0, 0, 0, 0)
            it.iconSize = 200
            it.iconPadding = 20
        }

        fitActionRow(row, buttons, icons)

        assertEquals(LinearLayout.HORIZONTAL, row.orientation)
        assertNull(buttons[0].icon)
        assertNull(buttons[1].icon)

        buttons.forEach { it.visibility = View.GONE }
        row.orientation = LinearLayout.VERTICAL
        fitActionRow(row, buttons, icons)
        assertEquals(LinearLayout.VERTICAL, row.orientation)
    }

    private fun button(row: LinearLayout, text: String) = MaterialButton(context).also {
        it.text = text
        row.addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }
}
