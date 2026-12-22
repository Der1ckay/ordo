/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.analysis

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.time.Duration
import me.zhanghai.android.files.R
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.ui.Motion
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The storage bar: parts, in-place moves, the light that passes over a gradient, and reduced motion. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-rUS-w480dp-h800dp-mdpi")
class StackedBarViewTest {
    private lateinit var controller: ActivityController<AppCompatActivity>
    private val activity: AppCompatActivity get() = controller.get()

    @Before
    fun setUp() {
        useRobolectricApplication()
        motion("off")
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles)
        controller.setup()
    }

    @After
    fun tearDown() {
        Settings.MOTION.putValue("full")
        if (::controller.isInitialized) controller.pause().stop().destroy()
    }

    @Test
    fun measuresToTheSpecAndDrawsAtEachSize() {
        val view = StackedBarView(activity)
        view.measure(exactly(300), exactly(24))
        assertEquals(300, view.measuredWidth)
        assertEquals(24, view.measuredHeight)
        view.measure(atMost(300), atMost(24))
        assertEquals(300, view.measuredWidth)
        assertEquals(24, view.measuredHeight)
        view.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        assertEquals(0, view.measuredWidth)

        view.setParts(listOf(Color.RED to 1L), 1L)
        for ((width, height) in listOf(40 to 8, 300 to 24, 800 to 48, 1 to 1)) {
            place(view, width, height, attach = false)
            val bitmap = render(view)
            assertEquals(width, bitmap.width)
            assertEquals(height, bitmap.height)
            if (width >= 40 && height >= 8) assertColor(bitmap, width / 2, height / 2, Color.RED)
        }
    }

    @Test
    fun anEmptyBarIsOnlyTheTrack() {
        val view = placed(200, 40, attach = false)
        val seen = mutableListOf<Float>()
        view.onProgress = { seen += it }
        view.setParts(emptyList(), 0L)
        assertEquals(1f, seen.last(), 0.001f)
        assertColor(render(view), 100, 20, track(view))
        view.replay()
        assertEquals(1f, seen.last(), 0.001f)
        assertColor(render(view), 100, 20, track(view))
    }

    @Test
    fun zerosAndNegativesDropOutAndTheMaxFollowsTheSum() {
        val view = placed(200, 40, attach = false)
        view.setParts(listOf(Color.RED to 0L, Color.BLUE to 5L, Color.GREEN to -3L), 5L)
        assertColor(render(view), 100, 20, Color.BLUE)

        view.setParts(listOf(Color.RED to 30L, Color.BLUE to 70L), 10L)
        val bitmap = render(view)
        assertColor(bitmap, 20, 20, Color.RED)
        assertColor(bitmap, 180, 20, Color.BLUE)
    }

    @Test
    fun twoPartsLeaveAGapAndATinyPartDrawsNothing() {
        val view = placed(200, 40, attach = false)
        view.setParts(listOf(Color.RED to 80L, Color.BLUE to 20L), 100L)
        val split = render(view)
        assertColor(split, 40, 20, Color.RED)
        assertColor(split, 180, 20, Color.BLUE)

        view.setParts(
            listOf(
                Color.RED to 10L, Color.GREEN to 10L, Color.BLUE to 10L,
                Color.YELLOW to 10L, Color.CYAN to 10L, Color.MAGENTA to 10L
            ),
            60L
        )
        place(view, 300, 40, attach = false)
        val many = render(view)
        assertColor(many, 10, 20, Color.RED)
        assertColor(many, 290, 20, Color.MAGENTA)

        view.setParts(listOf(Color.RED to 1L), 100_000L)
        place(view, 200, 40, attach = false)
        assertColor(render(view), 100, 20, track(view))
        view.setParts(listOf(Color.RED to 1L), 200L)
        render(view)
        assertColor(render(view), 100, 20, track(view))
    }

    @Test
    fun theSameNumbersDoNotRestartAndTheKeyStillChanges() {
        val view = placed(200, 40, attach = false)
        val seen = mutableListOf<Float>()
        view.onProgress = { seen += it }
        view.setParts(listOf(Color.RED to 50L), 100L, "a")
        val calls = seen.size
        assertEquals(1f, seen.last(), 0.001f)
        view.setParts(listOf(Color.RED to 50L), 100L, "b")
        assertEquals(calls, seen.size)

        motion("full")
        seen.clear()
        view.setParts(listOf(Color.RED to 80L), 100L, "b")
        assertEquals(0.625f, seen.first(), 0.03f)
        val started = seen.size
        view.setParts(listOf(Color.RED to 80L), 100L, "nope")
        assertEquals(started, seen.size)
        idle(600)
        assertEquals(1f, seen.last(), 0.02f)
        assertTrue(seen.size > started)
    }

    @Test
    fun theSameKeyMovesFromTheOldShare() {
        motion("full")
        val view = placed(200, 40, attach = true)
        val seen = mutableListOf<Float>()
        view.onProgress = { seen += it }
        view.setParts(listOf(Color.RED to 50L), 100L, "volume")
        sight(view)
        idle(1600)
        assertEquals(1f, seen.last(), 0.02f)
        assertColor(render(view), 40, 20, Color.RED)
        assertColor(render(view), 140, 20, track(view))

        seen.clear()
        view.setParts(listOf(Color.RED to 80L), 100L, "volume")
        assertEquals(0.625f, seen.first(), 0.03f)
        assertColor(render(view), 40, 20, Color.RED)
        assertColor(render(view), 140, 20, track(view))
        idle(600)
        assertEquals(1f, seen.last(), 0.02f)
        assertTrue(seen.size > 2)
        assertColor(render(view), 40, 20, Color.RED)
        assertColor(render(view), 140, 20, Color.RED)
        val settled = seen.size
        (view.parent as ViewGroup).removeView(view)
        assertEquals(settled, seen.size)
        assertEquals(1f, seen.last(), 0.02f)
    }

    @Test
    fun aDifferentKeyOrColourGrowsAgainFromEmpty() {
        motion("full")
        val view = placed(200, 40, attach = true)
        val seen = mutableListOf<Float>()
        view.onProgress = { seen += it }
        view.setParts(listOf(Color.RED to 50L), 100L, "volume")
        sight(view)
        idle(1600)
        seen.clear()
        view.setParts(listOf(Color.RED to 80L), 100L, "other")
        assertEquals(0f, seen.first(), 0.001f)
        assertColor(render(view), 100, 20, track(view))
        sight(view)
        idle(1600)
        assertEquals(1f, seen.last(), 0.02f)
        assertColor(render(view), 100, 20, Color.RED)

        seen.clear()
        view.setParts(listOf(Color.BLUE to 80L), 100L, "other")
        assertEquals(0f, seen.first(), 0.001f)
        assertColor(render(view), 100, 20, track(view))
    }

    @Test
    fun offScreenTheSameKeyStillMovesInPlace() {
        val view = placed(200, 40, attach = false)
        view.setParts(listOf(Color.RED to 50L), 100L, "volume")
        motion("full")
        val seen = mutableListOf<Float>()
        view.onProgress = { seen += it }
        view.setParts(listOf(Color.RED to 80L), 100L, "volume")
        assertEquals(0.625f, seen.first(), 0.03f)
        assertFalse(view.isAttachedToWindow)
        idle(600)
        assertEquals(1f, seen.last(), 0.02f)
        assertColor(render(view), 140, 20, Color.RED)
    }

    @Test
    fun aGradientRunsAcrossTheBarAndASingleBarGlows() {
        val view = placed(200, 24, attach = false)
        view.gradient = intArrayOf(Color.RED, Color.BLUE)
        view.setParts(listOf(Color.WHITE to 60L, Color.WHITE to 40L), 100L)
        val first = render(view)
        assertTrue(Color.red(first.getPixel(30, 12)) > Color.red(first.getPixel(170, 12)) + 20)
        assertTrue(Color.blue(first.getPixel(170, 12)) > Color.blue(first.getPixel(30, 12)) + 20)
        val second = render(view)
        assertTrue(Color.red(second.getPixel(30, 12)) > Color.red(second.getPixel(170, 12)) + 20)
        place(view, 280, 24, attach = false)
        render(view)

        val glow = placed(300, 8, attach = false)
        glow.gradient = intArrayOf(Color.GREEN, Color.CYAN)
        glow.setParts(listOf(Color.GREEN to 10L), 10L)
        render(glow)
        render(glow)
        place(glow, 240, 8, attach = false)
        val bitmap = render(glow)
        assertFalse(matches(bitmap.getPixel(40, 4), track(glow), 20))
    }

    @Test
    fun fullMotionSweepsTheLightAndSkipsItWhileHidden() {
        motion("full")
        val view = placed(300, 16, attach = true)
        view.gradient = intArrayOf(Color.RED, Color.BLUE)
        val seen = mutableListOf<Float>()
        view.onProgress = { seen += it }
        view.setParts(listOf(Color.WHITE to 100L), 100L, "shine")
        sight(view)
        idle(1500)
        assertEquals(1f, seen.last(), 0.02f)
        val calls = seen.size
        idle(400)
        assertEquals(calls, seen.size)
        render(view)
        idle(1000)
        view.visibility = View.GONE
        idle(4600)
        view.visibility = View.VISIBLE
        idle(4600)
        render(view)
        assertEquals(1f, seen.last(), 0.02f)
        assertEquals(calls, seen.size)
    }

    @Test
    fun holdCancelsTheGrowAndLeavingFillsTheBar() {
        motion("full")
        val growing = placed(200, 40, attach = true)
        val seen = mutableListOf<Float>()
        growing.onProgress = { seen += it }
        growing.setParts(listOf(Color.RED to 40L), 100L)
        // Seen, so the grow is started; the Robolectric frame clock runs a started grow to its end on the first
        // frame, so hold it before any frame has run.
        growing.viewTreeObserver.dispatchOnGlobalLayout()
        assertEquals(0f, seen.last(), 0.001f)
        growing.hold()
        assertEquals(0f, seen.last(), 0.001f)
        idle(2000)
        assertEquals(0f, seen.last(), 0.001f)
        assertColor(render(growing), 100, 20, track(growing))

        val leaving = placed(200, 40, attach = true)
        val left = mutableListOf<Float>()
        leaving.onProgress = { left += it }
        leaving.setParts(listOf(Color.RED to 70L), 100L)
        sight(leaving)
        idle(300)
        (leaving.parent as ViewGroup).removeView(leaving)
        assertEquals(1f, left.last(), 0.02f)
        assertColor(render(leaving), 80, 20, Color.RED)
    }

    @Test
    fun subtleMotionGrowsWithoutTheSweep() {
        motion("subtle")
        val view = placed(200, 40, attach = true)
        view.gradient = intArrayOf(Color.RED, Color.YELLOW)
        val seen = mutableListOf<Float>()
        view.onProgress = { seen += it }
        view.setParts(listOf(Color.RED to 100L), 100L)
        sight(view)
        idle(1600)
        assertEquals(1f, seen.last(), 0.02f)
        val calls = seen.size
        idle(2000)
        assertEquals(calls, seen.size)
        render(view)
        assertFalse(matches(render(view).getPixel(100, 20), track(view), 20))
    }

    @Test
    fun rtlStillPaintsFromTheLeft() {
        val view = placed(200, 40, attach = false)
        view.layoutDirection = View.LAYOUT_DIRECTION_RTL
        view.setParts(listOf(Color.RED to 30L, Color.BLUE to 70L), 100L)
        val bitmap = render(view)
        assertColor(bitmap, 20, 20, Color.RED)
        assertColor(bitmap, 180, 20, Color.BLUE)
    }

    @Test
    fun replayWithMotionOffDrawsTheFullBarAtOnce() {
        val view = placed(200, 40, attach = false)
        val seen = mutableListOf<Float>()
        view.onProgress = { seen += it }
        view.setParts(listOf(Color.RED to 50L), 100L, "volume")
        val calls = seen.size
        view.hold()
        assertEquals(calls, seen.size)
        assertColor(render(view), 40, 20, Color.RED)
        view.replay()
        assertEquals(1f, seen.last(), 0.001f)
        assertColor(render(view), 40, 20, Color.RED)
    }

    @Test
    fun replayGrowsTheSameBarBackIn() {
        motion("full")
        val view = placed(200, 40, attach = true)
        val seen = mutableListOf<Float>()
        view.onProgress = { seen += it }
        view.setParts(listOf(Color.RED to 50L), 100L, "volume")
        sight(view)
        idle(1600)
        assertEquals(1f, seen.last(), 0.02f)
        view.replay()
        assertEquals(0f, seen.last(), 0.02f)
        assertColor(render(view), 40, 20, track(view))
        sight(view)
        idle(1600)
        assertEquals(1f, seen.last(), 0.02f)
        assertColor(render(view), 40, 20, Color.RED)
    }

    @Test
    fun replayKeepsTheKeySoTheNextNumbersMoveInPlace() {
        motion("full")
        val view = placed(200, 40, attach = true)
        val seen = mutableListOf<Float>()
        view.onProgress = { seen += it }
        view.setParts(listOf(Color.RED to 50L), 100L, "volume")
        sight(view)
        idle(1600)
        assertEquals(1f, seen.last(), 0.02f)
        view.replay()
        sight(view)
        idle(1600)
        assertEquals(1f, seen.last(), 0.02f)
        seen.clear()
        view.setParts(listOf(Color.RED to 80L), 100L, "volume")
        assertEquals(0.625f, seen.first(), 0.03f)
    }

    private fun motion(value: String) {
        Settings.MOTION.putValue(value)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(value != "off", Motion.any)
        assertEquals(value == "full", Motion.full)
    }

    private fun placed(width: Int, height: Int, attach: Boolean): StackedBarView =
        place(StackedBarView(activity), width, height, attach)

    private fun place(view: StackedBarView, width: Int, height: Int, attach: Boolean): StackedBarView {
        (view.parent as? ViewGroup)?.removeView(view)
        if (!attach) {
            view.measure(exactly(width), exactly(height))
            view.layout(0, 0, width, height)
            return view
        }
        activity.findViewById<FrameLayout>(android.R.id.content)
            .addView(view, FrameLayout.LayoutParams(width, height))
        val decor = activity.window.decorView
        decor.measure(exactly(480), exactly(800))
        decor.layout(0, 0, 480, 800)
        view.viewTreeObserver.dispatchOnGlobalLayout()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(width, view.width)
        assertEquals(height, view.height)
        assertTrue(view.getGlobalVisibleRect(Rect()))
        return view
    }

    private fun sight(view: View) {
        view.viewTreeObserver.dispatchOnGlobalLayout()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun idle(millis: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
    }

    private fun track(view: View) = ContextCompat.getColor(view.context, R.color.chart_track)

    private fun render(view: View): Bitmap {
        val bitmap = Bitmap.createBitmap(
            view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888
        )
        view.draw(Canvas(bitmap))
        return bitmap
    }

    private fun matches(actual: Int, expected: Int, tolerance: Int): Boolean =
        listOf(24, 16, 8, 0).all { shift ->
            kotlin.math.abs(((actual shr shift) and 0xff) - ((expected shr shift) and 0xff)) <= tolerance
        }

    private fun assertColor(bitmap: Bitmap, x: Int, y: Int, expected: Int) {
        val actual = bitmap.getPixel(x, y)
        assertTrue(
            "pixel $x,$y was #${Integer.toHexString(actual)} expected #${Integer.toHexString(expected)}",
            matches(actual, expected, 16)
        )
    }

    private fun exactly(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY)

    private fun atMost(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.AT_MOST)
}
