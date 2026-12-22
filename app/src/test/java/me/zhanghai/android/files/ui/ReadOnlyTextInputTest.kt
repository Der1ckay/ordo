/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.textfield.TextInputLayout
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReadOnlyTextInputTest {
    @Test
    fun readOnlyEditTextDoesNotEditOrRequestFocusButRemainsClickable() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        activity.setTheme(R.style.Theme_MaterialFiles)
        val editText = ReadOnlyTextInputEditText(activity)
        var clicks = 0
        editText.setText("Existing value")
        editText.setOnClickListener { clicks++ }

        assertFalse(editText.isFocusable)
        assertFalse(editText.isFocusableInTouchMode)
        assertNull(editText.keyListener)
        assertFalse(editText.onCheckIsTextEditor())
        assertFalse(editText.isTextSelectable)
        editText.performClick()

        assertEquals("Existing value", editText.text.toString())
        assertEquals(1, clicks)

        editText.setTextIsSelectable(true)
        assertTrue(editText.isTextSelectable)
        assertTrue(editText.isFocusable)
    }

    @Test
    fun readOnlyInputLayoutShowsDropdownOnlyForNonSelectableEditText() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        activity.setTheme(R.style.Theme_MaterialFiles)

        val dropdownLayout = ReadOnlyTextInputLayout(activity).apply {
            addView(ReadOnlyTextInputEditText(activity))
        }
        assertEquals(TextInputLayout.END_ICON_CUSTOM, dropdownLayout.endIconMode)

        val selectableLayout = ReadOnlyTextInputLayout(activity).apply {
            addView(ReadOnlyTextInputEditText(activity).apply { setTextIsSelectable(true) })
        }
        assertEquals(TextInputLayout.END_ICON_NONE, selectableLayout.endIconMode)
    }
}
