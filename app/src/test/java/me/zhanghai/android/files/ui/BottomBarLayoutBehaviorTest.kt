/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import androidx.appcompat.view.ContextThemeWrapper
import com.google.android.material.shape.MaterialShapeDrawable
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class BottomBarLayoutBehaviorTest {
    @Test
    fun colorBackgroundBecomesElevationAwareMaterialShape() {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MaterialFiles)
        val attributes = Robolectric.buildAttributeSet()
            .addAttribute(android.R.attr.background, "#ff654321")
            .build()
        val layout = BottomBarLayout(context, attributes)

        assertTrue(layout.background is MaterialShapeDrawable)
        val background = layout.background as MaterialShapeDrawable
        assertEquals(0xFF654321.toInt(), background.fillColor!!.defaultColor)
        layout.elevation = 9f
        assertEquals(9f, background.elevation)
    }
}
