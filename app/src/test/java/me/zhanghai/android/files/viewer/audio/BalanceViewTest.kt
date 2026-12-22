/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.audio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.color.MaterialColors
import kotlin.math.abs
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

/** The balance picture, drawn for real: the side the balance moves away from gets the lower bar. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-rUS-w480dp-h800dp-mdpi")
class BalanceViewTest {
    private lateinit var controller: ActivityController<AppCompatActivity>

    @Before
    fun setUp() {
        useRobolectricApplication()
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

    private fun view(balance: Int, enabled: Boolean = true) = BalanceView(controller.get()).apply {
        this.balance = balance
        isEnabled = enabled
        setBackgroundSurface(Color.WHITE)
        measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY))
        layout(0, 0, 320, 120)
    }

    /** Opaque accent pixels in the left and right half. */
    private fun accentHalves(view: BalanceView): Pair<Int, Int> {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val accent = MaterialColors.getColor(view, androidx.appcompat.R.attr.colorPrimary)
        var left = 0
        var right = 0
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
            val pixel = bitmap.getPixel(x, y)
            if (Color.alpha(pixel) > 230 && abs(Color.red(pixel) - Color.red(accent)) < 24 &&
                abs(Color.green(pixel) - Color.green(accent)) < 24 && abs(Color.blue(pixel) - Color.blue(accent)) < 24
            ) {
                if (x < bitmap.width / 2) left++ else if (x >= bitmap.width / 2) right++
            }
        }
        return left to right
    }

    @Test
    fun centredBothSidesAreEqual() {
        val (left, right) = accentHalves(view(0))
        assertTrue("$left vs $right", abs(left - right) <= left / 20 + 2)
    }

    @Test
    fun theOtherSideGoesDown() {
        val (leftForLeft, rightForLeft) = accentHalves(view(-100))
        assertTrue("$leftForLeft > $rightForLeft", leftForLeft > rightForLeft)
        val (leftForRight, rightForRight) = accentHalves(view(100))
        assertTrue("$rightForRight > $leftForRight", rightForRight > leftForRight)
    }

    @Test
    fun theValueStaysInRangeAndDisabledIsFainter() {
        assertEquals(100, view(250).balance)
        assertEquals(-100, view(-250).balance)
        val enabled = accentHalves(view(0)).let { it.first + it.second }
        val disabled = accentHalves(view(0, enabled = false)).let { it.first + it.second }
        assertTrue("$disabled < $enabled", disabled < enabled)
    }
}
