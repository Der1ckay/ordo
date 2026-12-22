/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.view.View
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChoicePictogramDrawableTest {
    private lateinit var context: android.content.Context

    @Before
    fun setUp() {
        useRobolectricApplication()
        context = Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity::class.java)
            .also { it.get().setTheme(R.style.Theme_MaterialFiles_Material3) }.get()
    }

    @Test
    fun choiceModeUsesTileBoundsAndDrawsOnlyInsideTheAssignedBounds() {
        val drawable = ChoicePictogramDrawable(context, ChoicePictogramDrawable.Kind.NIGHT_ON)
        assertEquals((89 * context.resources.displayMetrics.density).toInt(), drawable.intrinsicWidth)
        assertEquals((55 * context.resources.displayMetrics.density).toInt(), drawable.intrinsicHeight)
        drawable.bounds = Rect(5, 7, 94, 62)
        val bitmap = Bitmap.createBitmap(100, 70, Bitmap.Config.ARGB_8888)

        drawable.draw(Canvas(bitmap))

        assertEquals(Color.TRANSPARENT, bitmap.getPixel(0, 0))
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(99, 69))
        assertTrue((5 until 94).any { x -> (7 until 62).any { y -> Color.alpha(bitmap.getPixel(x, y)) > 0 } })
    }

    @Test
    fun iconModeUsesCompactBoundsAndZeroAlphaClearsEveryDrawnPixel() {
        val drawable = ChoicePictogramDrawable(context, ChoicePictogramDrawable.Kind.MOTION_OFF, icon = true)
        val size = (24 * context.resources.displayMetrics.density).toInt()
        assertEquals(size, drawable.intrinsicWidth)
        assertEquals(size, drawable.intrinsicHeight)
        drawable.bounds = Rect(0, 0, size, size)
        drawable.setAlpha(0)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)

        drawable.draw(Canvas(bitmap))

        assertTrue((0 until size).all { x -> (0 until size).all { y -> Color.alpha(bitmap.getPixel(x, y)) == 0 } })
    }

    @Test
    fun everyChoiceKindRendersWithinItsTileIncludingRtlAndIconVariants() {
        ChoicePictogramDrawable.Kind.entries.forEach { kind ->
            val drawable = ChoicePictogramDrawable(context, kind)
            drawable.bounds = Rect(5, 7, 94, 62)
            if (kind == ChoicePictogramDrawable.Kind.ELLIPSIZE_MARQUEE) {
                drawable.setLayoutDirection(View.LAYOUT_DIRECTION_RTL)
            }
            val bitmap = Bitmap.createBitmap(100, 70, Bitmap.Config.ARGB_8888)

            drawable.draw(Canvas(bitmap))

            assertEquals("Outside $kind", Color.TRANSPARENT, bitmap.getPixel(0, 0))
            assertTrue(
                "$kind did not draw",
                (5 until 94).any { x -> (7 until 62).any { y -> Color.alpha(bitmap.getPixel(x, y)) > 0 } }
            )
        }

        val followIcon = ChoicePictogramDrawable(context, ChoicePictogramDrawable.Kind.NIGHT_FOLLOW, icon = true)
        followIcon.bounds = Rect(0, 0, 24, 24)
        followIcon.draw(Canvas(Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)))
    }
}
