/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.appcompat.view.ContextThemeWrapper
import com.google.android.material.color.MaterialColors
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CoordinatorAppBarLayoutTest {
    @Test
    fun liftedBarDrawsOutlineHairlineAtItsBottomEdge() {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MaterialFiles)
        val layout = CoordinatorAppBarLayout(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            addView(View(context), android.widget.LinearLayout.LayoutParams(-1, 40))
        }
        layout.measure(exactly(100), exactly(40))
        layout.layout(0, 0, 100, 40)
        val bitmap = Bitmap.createBitmap(100, 40, Bitmap.Config.ARGB_8888)

        layout.draw(Canvas(bitmap))
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(50, 39))

        layout.isLifted = true
        layout.draw(Canvas(bitmap))
        val expected = MaterialColors.getColor(
            layout, com.google.android.material.R.attr.colorOutlineVariant
        )
        assertEquals(expected, bitmap.getPixel(50, 39))
        assertTrue(layout.fitsSystemWindows)
    }

    private fun exactly(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
}
