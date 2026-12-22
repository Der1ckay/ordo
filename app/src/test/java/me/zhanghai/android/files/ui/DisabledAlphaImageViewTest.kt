/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.ContextThemeWrapper
import me.zhanghai.android.files.R
import me.zhanghai.android.files.util.getFloatByAttr
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
class DisabledAlphaImageViewTest {
    @Test
    fun enabledUsesFullAlphaAndDisabledAppliesThemeDisabledAlpha() {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MaterialFiles)
        val view = DisabledAlphaImageView(context)
        val drawable = ColorDrawable(Color.BLACK)

        view.isEnabled = true
        view.setImageDrawable(drawable)
        assertEquals(0xFF, view.imageAlpha)

        view.isEnabled = false
        val expected = (context.getFloatByAttr(android.R.attr.disabledAlpha) * 0xFF).roundToInt()
        assertEquals(expected, view.imageAlpha)

        view.isEnabled = true
        assertEquals(0xFF, view.imageAlpha)
    }

    @Test
    fun settingDrawableWhileDisabledRefreshesAlpha() {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MaterialFiles)
        val view = DisabledAlphaImageView(context)
        view.isEnabled = false
        view.setImageDrawable(ColorDrawable(Color.RED))
        val expected = (context.getFloatByAttr(android.R.attr.disabledAlpha) * 0xFF).roundToInt()
        assertEquals(expected, view.imageAlpha)
    }
}
