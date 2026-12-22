/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.audio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import java.time.Duration
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The music player's backdrop drawn with Android's real graphics on Android 12L (the path before the AGSL shader):
 * nothing before a cover, the enlarged cover under its veil, colour fields without a cover, and a crossfade that
 * lets the previous look go once it is over.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [32], qualifiers = "en-rUS-w480dp-h800dp-mdpi")
class PlayerAtmosphereViewTest {
    private lateinit var view: PlayerAtmosphereView

    @Before
    fun setUp() {
        useRobolectricApplication()
        view = PlayerAtmosphereView(RuntimeEnvironment.getApplication())
        view.measure(
            View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 100, 100)
    }

    private fun centre(): Int {
        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        return bitmap.getPixel(50, 50)
    }

    private fun solid(color: Int): Bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    @Test
    fun nothingIsDrawnBeforeACover() {
        assertEquals(0, Color.alpha(centre()))
        assertEquals(0, view.veilColor)
    }

    @Test
    fun theCoverShowsUnderItsVeil() {
        view.show(PlayerAtmosphereView.Look(solid(Color.BLUE), IntArray(0), Color.BLACK, 0f))
        val clear = centre()
        assertTrue(Integer.toHexString(clear), Color.blue(clear) > 200 && Color.red(clear) < 50)
        // A full white veil covers it.
        view.show(PlayerAtmosphereView.Look(solid(Color.BLUE), IntArray(0), Color.WHITE, 1f))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        val veiled = centre()
        assertTrue(Integer.toHexString(veiled), Color.red(veiled) > 200 && Color.green(veiled) > 200)
        assertEquals(Color.WHITE, view.veilColor)
    }

    @Test
    fun withoutACoverTheColourFieldsTintTheVeil() {
        view.show(PlayerAtmosphereView.Look(null, intArrayOf(Color.RED), Color.BLACK, 0f))
        val tinted = centre()
        assertTrue(Integer.toHexString(tinted), Color.red(tinted) > 40 && Color.green(tinted) < 20)
        assertEquals(255, Color.alpha(tinted))
    }
}
