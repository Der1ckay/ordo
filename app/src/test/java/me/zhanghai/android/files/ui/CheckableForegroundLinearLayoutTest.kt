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
class CheckableForegroundLinearLayoutTest {
    @Test
    fun checkedToggleAndDrawableState() {
        val view = CheckableForegroundLinearLayout(RuntimeEnvironment.getApplication())
        assertFalse(view.isChecked)
        assertFalse(android.R.attr.state_checked in view.drawableState)

        view.isChecked = true
        assertTrue(view.isChecked)
        assertTrue(android.R.attr.state_checked in view.drawableState)

        view.toggle()
        assertFalse(view.isChecked)
        assertFalse(android.R.attr.state_checked in view.drawableState)

        view.setChecked(true)
        assertTrue(view.isChecked)
        assertTrue(android.R.attr.state_checked in view.drawableState)
    }

    @Test
    fun allConstructorsCreateUncheckedLayout() {
        val context = RuntimeEnvironment.getApplication()
        assertFalse(CheckableForegroundLinearLayout(context).isChecked)
        assertFalse(CheckableForegroundLinearLayout(context, null).isChecked)
        assertFalse(CheckableForegroundLinearLayout(context, null, 0).isChecked)
        assertFalse(CheckableForegroundLinearLayout(context, null, 0, 0).isChecked)
    }
}
