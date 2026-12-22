/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.ContextThemeWrapper
import me.zhanghai.android.files.R
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class CheckableItemBackgroundTest {
    @Test
    fun createUsesCheckedGradientAndTransparentDefault() {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MaterialFiles)
        val drawable = CheckableItemBackground.create(insetDp = 8f, cornerSizeDp = 12f, context = context)
        assertNotNull(drawable)

        drawable.state = intArrayOf(android.R.attr.state_checked)
        assertTrue(drawable.current is GradientDrawable || drawable.current.current is GradientDrawable)

        drawable.state = intArrayOf()
        val unchecked = drawable.current
        assertTrue(
            unchecked is ColorDrawable || unchecked.current is ColorDrawable
        )
        assertFalse(android.R.attr.state_checked in drawable.state)
    }
}
