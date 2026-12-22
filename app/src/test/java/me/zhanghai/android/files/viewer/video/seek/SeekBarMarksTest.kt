/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.video.seek

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.slider.Slider
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Chapter ticks and the A-B stretch over the video seek bar, drawn with Android's real graphics: a white tick at each
 * chapter but the first, the accent band between A and B, nothing before the length is known, mirrored right to left.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-rUS-w480dp-h800dp-mdpi")
class SeekBarMarksTest {
    private lateinit var controller: ActivityController<AppCompatActivity>
    private lateinit var slider: Slider
    private lateinit var marks: SeekBarMarks

    @Before
    fun setUp() {
        useRobolectricApplication()
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles)
        controller.setup()
        val activity = controller.get()
        slider = Slider(activity)
        activity.setContentView(FrameLayout(activity).apply { addView(slider, FrameLayout.LayoutParams(400, 60)) })
        slider.measure(
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(60, View.MeasureSpec.EXACTLY)
        )
        slider.layout(0, 0, 400, 60)
        marks = SeekBarMarks(slider, Color.RED)
        marks.setBounds(0, 0, 400, 60)
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
    }

    private fun drawn(): Bitmap =
        Bitmap.createBitmap(400, 60, Bitmap.Config.ARGB_8888).also { marks.draw(Canvas(it)) }

    private fun x(share: Float, rtl: Boolean = false): Int =
        (slider.trackSidePadding + slider.trackWidth * (if (rtl) 1 - share else share)).toInt()

    @Test
    fun chaptersAndTheLoopAreDrawnWhereTheyAre() {
        marks.durationMs = 100_000
        marks.chapterStartsMs = longArrayOf(0, 50_000)
        marks.ab = SeekLogic.AbRepeat(20_000, 80_000)
        val bitmap = drawn()
        // The tick of the second chapter: white in the middle.
        val tick = bitmap.getPixel(x(0.5f), 30)
        assertTrue(Integer.toHexString(tick), Color.red(tick) > 200 && Color.green(tick) > 200 && Color.alpha(tick) > 150)
        // The loop's band between A and B: the accent, see-through.
        val band = bitmap.getPixel(x(0.35f), 30)
        assertTrue(Integer.toHexString(band), Color.red(band) > 200 && Color.green(band) < 50 && Color.alpha(band) in 1..200)
        // Before A nothing, and the first chapter (at 0) gets no tick.
        assertEquals(0, Color.alpha(bitmap.getPixel(x(0.1f), 30)))
        assertEquals(0, Color.alpha(bitmap.getPixel(x(0f) + 1, 30)))
    }

    @Test
    fun withoutALengthNothingIsDrawn() {
        marks.chapterStartsMs = longArrayOf(10_000, 50_000)
        marks.ab = SeekLogic.AbRepeat(20_000, 80_000)
        val bitmap = drawn()
        for (x in 0 until 400 step 10) assertEquals(0, Color.alpha(bitmap.getPixel(x, 30)))
    }

    @Test
    fun rightToLeftMirrorsTheMarks() {
        slider.layoutDirection = View.LAYOUT_DIRECTION_RTL
        marks.durationMs = 100_000
        marks.ab = SeekLogic.AbRepeat(aMs = 20_000)
        val bitmap = drawn()
        // Only A: its mark stands at 20 % from the right.
        assertTrue(Color.alpha(bitmap.getPixel(x(0.2f, rtl = true), 30)) > 200)
        assertEquals(0, Color.alpha(bitmap.getPixel(x(0.2f), 30)))
    }
}
