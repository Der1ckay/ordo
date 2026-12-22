/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.graphics.Insets
import android.graphics.Rect
import android.view.WindowInsets
import androidx.appcompat.view.ContextThemeWrapper
import com.google.android.material.shape.MaterialShapeDrawable
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class NavigationFrameLayoutBehaviorTest {
    @Test
    fun colorBackgroundBecomesElevationAwareShapeAndInsetsAreNotConsumed() {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MaterialFiles)
        val attributes = Robolectric.buildAttributeSet()
            .addAttribute(android.R.attr.background, "#ff123456")
            .build()
        val layout = NavigationFrameLayout(context, attributes)
        val background = layout.background

        assertTrue(background is MaterialShapeDrawable)
        assertEquals(0xFF123456.toInt(), (background as MaterialShapeDrawable).fillColor!!.defaultColor)
        layout.elevation = 13f
        assertEquals(13f, background.elevation)
        @Suppress("DEPRECATION")
        val insets = WindowInsets.Builder().setSystemWindowInsets(Insets.of(1, 2, 3, 4)).build()
        assertSame(insets, layout.onApplyWindowInsets(insets))
    }
}
