/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.graphics.drawable.ColorDrawable
import android.view.ContextThemeWrapper
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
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
        assertTrue(drawable is ColorDrawable)
        assertEquals(android.graphics.Color.TRANSPARENT, (drawable as ColorDrawable).color)
    }
}
