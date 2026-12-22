/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class CheckableViewTest {
    @Test
    fun checkedToggleAndDrawableState() {
        val view = CheckableView(RuntimeEnvironment.getApplication())
        assertFalse(view.isChecked)
        assertFalse(android.R.attr.state_checked in view.drawableState)

        view.isChecked = true
        assertTrue(view.isChecked)
        assertTrue(android.R.attr.state_checked in view.drawableState)

        view.isChecked = true
        assertTrue(view.isChecked)

        view.toggle()
        assertFalse(view.isChecked)
        assertFalse(android.R.attr.state_checked in view.drawableState)

        view.toggle()
        assertTrue(view.isChecked)
        assertTrue(android.R.attr.state_checked in view.drawableState)

        view.setChecked(false)
        assertFalse(view.isChecked)
        assertFalse(android.R.attr.state_checked in view.drawableState)
    }

    @Test
    fun allConstructorsCreateUncheckedView() {
        val context = RuntimeEnvironment.getApplication()
        assertFalse(CheckableView(context).isChecked)
        assertFalse(CheckableView(context, null).isChecked)
        assertFalse(CheckableView(context, null, 0).isChecked)
        assertFalse(CheckableView(context, null, 0, 0).isChecked)
    }
}
