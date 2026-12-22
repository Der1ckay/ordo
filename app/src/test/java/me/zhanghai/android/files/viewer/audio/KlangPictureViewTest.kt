/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.audio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.color.MaterialColors
import me.zhanghai.android.files.R
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * The pictures of the Klang sheet, drawn for real: every kind shows "on" in the accent colour and "off" stepped back,
 * a disabled picture is fainter still, and a stronger setting draws a stronger picture.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-rUS-w480dp-h800dp-mdpi")
class KlangPictureViewTest {
    private lateinit var controller: ActivityController<AppCompatActivity>
    private val activity: AppCompatActivity get() = controller.get()

    @Before
    fun setUp() {
        useRobolectricApplication()
        // Still pictures: no loop, the same phase on every draw.
        Settings.MOTION.putValue("off")
        shadowOf(Looper.getMainLooper()).idle()
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles)
        controller.setup()
    }

    @After
    fun tearDown() {
        Settings.MOTION.putValue("full")
        controller.pause().stop().destroy()
    }

    private fun picture(kind: KlangPictureView.Kind, on: Boolean, value: Float, enabled: Boolean = true) =
        KlangPictureView(activity).apply {
            this.kind = kind
            isEnabled = enabled
            setState(on, value)
            measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
            layout(0, 0, measuredWidth, measuredHeight)
        }

    private fun render(view: View): Bitmap =
        Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }

    /** Pixels drawn in the accent colour (any visible opacity). */
    private fun accentPixels(bitmap: Bitmap, accent: Int): Int {
        var count = 0
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
            val pixel = bitmap.getPixel(x, y)
            if (Color.alpha(pixel) > 40 && abs(Color.red(pixel) - Color.red(accent)) < 24 &&
                abs(Color.green(pixel) - Color.green(accent)) < 24 && abs(Color.blue(pixel) - Color.blue(accent)) < 24
            ) count++
        }
        return count
    }

    /** All drawn ink, weighted by its opacity. */
    private fun ink(bitmap: Bitmap): Long {
        var sum = 0L
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) sum += Color.alpha(bitmap.getPixel(x, y))
        return sum
    }

    @Test
    fun itIs144By55Dp() {
        val view = picture(KlangPictureView.Kind.BASS, on = false, value = 0f)
        assertEquals(144, view.measuredWidth)
        assertEquals(55, view.measuredHeight)
        view.measure(View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        assertEquals(200, view.measuredWidth)
    }

    @Test
    fun everyKindDrawsOnInTheAccentAndOffSteppedBack() {
        for (kind in KlangPictureView.Kind.entries) {
            val on = picture(kind, on = true, value = 0.8f)
            val accent = MaterialColors.getColor(on, androidx.appcompat.R.attr.colorPrimary)
            val onPixels = accentPixels(render(on), accent)
            val offPixels = accentPixels(render(picture(kind, on = false, value = 0.8f)), accent)
            assertTrue("$kind on $onPixels", onPixels > 0)
            assertTrue("$kind on $onPixels vs off $offPixels", onPixels > offPixels)
        }
    }

    @Test
    fun aDisabledPictureIsFainter() {
        for (kind in KlangPictureView.Kind.entries) {
            val enabled = ink(render(picture(kind, on = true, value = 0.8f)))
            val disabled = ink(render(picture(kind, on = true, value = 0.8f, enabled = false)))
            assertTrue("$kind $disabled < $enabled", disabled < enabled)
        }
    }

    @Test
    fun aStrongerBassDrawsHigherWaves() {
        val weak = ink(render(picture(KlangPictureView.Kind.BASS, on = true, value = 0.1f)))
        val strong = ink(render(picture(KlangPictureView.Kind.BASS, on = true, value = 1f)))
        assertTrue("$weak < $strong", weak < strong)
    }

    @Test
    fun theSameStateAgainChangesNothingAndANewOneIsDrawnAtOnceWhenStill() {
        val view = picture(KlangPictureView.Kind.CLARITY, on = false, value = 0.5f)
        val off = ink(render(view))
        view.setState(false, 0.5f)
        assertEquals(off, ink(render(view)))
        // Without motion there is no transition: the next frame shows the new state.
        view.setState(true, 0.5f)
        assertTrue(ink(render(view)) > off)
    }
}
