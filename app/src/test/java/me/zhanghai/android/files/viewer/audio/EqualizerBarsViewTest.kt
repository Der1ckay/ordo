/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.audio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The playing song's three bars, drawn with Android's real graphics: at rest they keep their staggered shape. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-rUS-w480dp-h800dp-mdpi")
class EqualizerBarsViewTest {
    private lateinit var view: EqualizerBarsView

    @Before
    fun setUp() {
        useRobolectricApplication()
        view = EqualizerBarsView(RuntimeEnvironment.getApplication())
        view.color = Color.RED
        view.measure(
            View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 100, 100)
    }

    private fun drawn(): Bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }

    @Test
    fun atRestTheMiddleBarIsTallestAndTheFirstShortest() {
        // Not attached to a window: still, even while "playing".
        view.setPlaying(true)
        val bitmap = drawn()
        // Bars of 10 px with 10 px gaps from x = 25, standing on y = 75 in a 50 px box: 55 %, 100 %, 75 % high.
        assertEquals(Color.RED, bitmap.getPixel(50, 30))
        assertEquals(0, Color.alpha(bitmap.getPixel(30, 30)))
        assertEquals(Color.RED, bitmap.getPixel(30, 60))
        assertEquals(Color.RED, bitmap.getPixel(70, 45))
        assertEquals(0, Color.alpha(bitmap.getPixel(70, 32)))
        // Between the bars: nothing.
        assertEquals(0, Color.alpha(bitmap.getPixel(40, 60)))
        assertEquals(Color.RED, view.color)
    }
}
