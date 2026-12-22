/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.InsetDrawable
import android.view.View
import me.zhanghai.android.files.compat.layoutDirectionCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AutoMirrorDrawableTest {
    @Test
    fun rtlSwapsHorizontalPaddingAndReportsAutoMirrored() {
        val inner = InsetDrawable(ColorDrawable(Color.BLUE), 10, 1, 20, 2)
        val drawable = AutoMirrorDrawable(inner)
        drawable.setBounds(0, 0, 100, 50)
        assertTrue(drawable.isAutoMirrored)

        drawable.layoutDirectionCompat = View.LAYOUT_DIRECTION_LTR
        val ltr = Rect()
        assertTrue(drawable.getPadding(ltr))
        assertEquals(10, ltr.left)
        assertEquals(20, ltr.right)

        drawable.layoutDirectionCompat = View.LAYOUT_DIRECTION_RTL
        val rtl = Rect()
        assertTrue(drawable.getPadding(rtl))
        assertEquals(20, rtl.left)
        assertEquals(10, rtl.right)
        assertEquals(1, rtl.top)
        assertEquals(2, rtl.bottom)
    }

    @Test
    fun layoutDirectionChangeInvalidatesAndConstantStateWraps() {
        val drawable = AutoMirrorDrawable(ColorDrawable(Color.RED))
        assertTrue(drawable.onLayoutDirectionChanged(View.LAYOUT_DIRECTION_RTL))

        val state = drawable.constantState
        assertNotNull(state)
        val copy = state!!.newDrawable() as AutoMirrorDrawable
        assertTrue(copy.isAutoMirrored)

        val bitmap = Bitmap.createBitmap(20, 10, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        copy.setBounds(0, 0, 20, 10)
        copy.layoutDirectionCompat = View.LAYOUT_DIRECTION_RTL
        copy.draw(canvas)
        copy.layoutDirectionCompat = View.LAYOUT_DIRECTION_LTR
        copy.draw(canvas)
    }
}
