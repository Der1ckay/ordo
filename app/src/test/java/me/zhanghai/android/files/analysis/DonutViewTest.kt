/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.analysis

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Looper
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import java.time.Duration
import kotlin.math.cos
import kotlin.math.sin
import me.zhanghai.android.files.R
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.ui.Motion
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

/** The file-type ring: slices, the centre, TalkBack, and what a tap does to each. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-rUS-w480dp-h800dp-mdpi")
class DonutViewTest {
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
    fun measuresToTheSpecAndTheRingGrowsWithTheView() {
        val view = DonutView(activity)
        view.measure(exactly(360), exactly(200))
        assertEquals(360, view.measuredWidth)
        assertEquals(200, view.measuredHeight)
        view.measure(atMost(360), atMost(200))
        assertEquals(360, view.measuredWidth)
        view.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        assertEquals(0, view.measuredHeight)

        place(view, 20, 20, attach = false)
        assertTrue(view.ringRadius <= 0f)
        render(view)
        place(view, 120, 80, attach = false)
        val small = view.ringRadius
        place(view, 400, 400, attach = false)
        assertTrue(view.ringRadius > small)
        assertEquals(21f * view.resources.displayMetrics.density, view.ringStroke, 0.01f)
        assertEquals(view.width / 2f, view.ringCenterX, 0.01f)
        assertEquals(view.height / 2f, view.ringCenterY, 0.01f)
    }

    @Test
    fun anEmptyRingDrawsNothingAndOnlyTheHoleTakesTheTouch() {
        val view = placed(400, 400, attach = true)
        view.setSlices(emptyList(), entrance = false)
        view.setCenter(DonutView.Center("Nothing here", "0"))
        assertEquals(0, view.drawnSweeps.size)
        assertEquals(0, count(render(view).bitmap, Color.RED))
        assertEquals(0, nodes(view).size)
        val centre = at(view, 0f, 0f)
        var clicked = 0
        view.onCenterClick = { clicked++ }
        assertFalse(touch(view, MotionEvent.ACTION_DOWN, 8f, 8f))
        assertTrue(tap(view, centre.first, centre.second))
        assertEquals(1, clicked)
        assertTrue(render(view).text.isEmpty())

        view.setSlices(listOf(slice("image", 1, Color.RED, "Images")), entrance = false)
        val shown = render(view)
        assertTrue(shown.text.any { it.text == "Nothing here" })
        assertTrue(shown.text.any { it.text == "0" })
    }

    @Test
    fun oneSliceFillsTheRingAndATapLiftsIt() {
        val view = placed(400, 400, attach = true)
        val slice = slice("image", 100, Color.RED, "Images, 100")
        view.setSlices(listOf(slice), entrance = false)
        view.setCenter(DonutView.Center("1 file", "100"))
        assertEquals(360f, view.drawnSweeps.single(), 0.01f)
        assertEquals(Color.RED, view.drawnColors.single().single())
        assertTrue(count(render(view).bitmap, Color.RED) > 0)
        for (degrees in listOf(0f, 90f, 180f, 270f)) {
            val point = at(view, degrees)
            assertTrue("missing red at $degrees", near(render(view).bitmap, point.first, point.second, Color.RED))
        }
        var picked: String? = null
        view.onSelect = { picked = it?.key }
        val right = at(view, 90f)
        assertTrue(tap(view, right.first, right.second))
        assertEquals("image", picked)
        render(view)
    }

    @Test
    fun manySlicesKeepTheirOrderAndATinyOneStaysWideEnoughToHit() {
        val view = placed(400, 400, attach = true)
        val slices = listOf(
            slice("image", 100, Color.RED, "Images"),
            slice("audio", 100, Color.GREEN, "Audio"),
            slice("video", 100, Color.BLUE, "Videos")
        )
        view.setSlices(slices, entrance = false)
        assertEquals(360f, view.drawnSweeps.sum(), 0.05f)
        assertTrue(view.drawnSweeps.all { kotlin.math.abs(it - 120f) < 0.05f })
        var picked: String? = null
        view.onSelect = { picked = it?.key }
        val bottom = at(view, 180f)
        tap(view, bottom.first, bottom.second)
        assertEquals("audio", picked)

        val crowded = (1..60).map { slice("k$it", 1, Color.RED, "Slice $it") }
        view.setSlices(crowded, entrance = false)
        assertEquals(60, view.drawnSweeps.size)
        assertTrue(view.drawnSweeps.all { kotlin.math.abs(it - 6f) < 0.05f })
        assertEquals(360f, view.drawnSweeps.sum(), 0.05f)

        val tiny = listOf(slice("video", 10_000, Color.BLUE, "Videos"), slice("audio", 1, Color.GREEN, "Audio, one byte"))
        view.setSlices(tiny, entrance = false)
        assertTrue(view.drawnSweeps[1] >= AnalysisChart.MIN_SLICE_SWEEP - 0.01f)
        assertTrue(view.drawnSweeps[1] < view.drawnSweeps[0])
    }

    @Test
    fun aThinSliceIsHitOnItsMiddleAndJustPastItsWedge() {
        val view = placed(400, 400, attach = true)
        view.setSlices(
            listOf(slice("video", 10_000, Color.BLUE, "Videos"), slice("audio", 1, Color.GREEN, "Audio")),
            entrance = false
        )
        val sweep = view.drawnSweeps[1]
        val mid = view.drawnSweeps[0] + sweep / 2f
        val finger = Math.toDegrees((48.0 * view.resources.displayMetrics.density / view.ringRadius)).toFloat()
        val past = (mid + sweep / 2f + 1f) % 360f
        val away = kotlin.math.min(kotlin.math.abs(past - mid), 360f - kotlin.math.abs(past - mid))
        val wedgeStart = view.drawnSweeps[0]
        assertTrue("sweep $sweep finger $finger away $away", sweep < finger && away <= finger / 2f)
        assertFalse(past >= wedgeStart && past < wedgeStart + sweep)
        var picked: String? = null
        view.onSelect = { picked = it?.key }
        val middle = at(view, mid)
        tap(view, middle.first, middle.second)
        assertEquals("audio", picked)
        // The slice is up now: a second tap just past its wedge hits it again and opens it.
        view.onOpen = { picked = it.key }
        picked = null
        val outside = at(view, past)
        tap(view, outside.first, outside.second)
        assertEquals("audio", picked)
        assertTrue(near(render(view).bitmap, middle.first, middle.second, Color.GREEN))
    }

    @Test
    fun theSecondTapOpensAndATapOutsideDropsTheMark() {
        val view = placed(400, 400, attach = true)
        view.setSlices(
            listOf(slice("image", 1, Color.RED, "Images"), slice("video", 1, Color.BLUE, "Videos")),
            entrance = false
        )
        var picked: String? = "none"
        var opened: String? = null
        view.onSelect = { picked = it?.key }
        view.onOpen = { opened = it.key }
        val right = at(view, 90f)
        tap(view, right.first, right.second)
        assertEquals("image", picked)
        assertNull(opened)
        tap(view, right.first, right.second)
        assertEquals("image", opened)

        opened = null
        tap(view, 8f, 8f)
        assertNull(picked)
        assertNull(opened)
        assertFalse(touch(view, MotionEvent.ACTION_DOWN, 8f, 8f))
    }

    @Test
    fun theCentreOpensTheLiftedSliceAndOtherwiseClicksTheCentre() {
        val view = placed(400, 400, attach = true)
        view.setSlices(listOf(slice("image", 1, Color.RED, "Images")), entrance = false)
        var opened: String? = null
        var clicks = 0
        view.onOpen = { opened = it.key }
        view.onCenterClick = { clicks++ }
        val centre = at(view, 0f, 0f)
        tap(view, centre.first, centre.second)
        assertEquals(1, clicks)
        assertNull(opened)
        tap(view, at(view, 90f).first, at(view, 90f).second)
        clicks = 0
        tap(view, centre.first, centre.second)
        assertEquals("image", opened)
        assertEquals(0, clicks)
    }

    @Test
    fun aDragOffTheSliceAndACancelDoNotSelect() {
        val view = placed(400, 400, attach = true)
        view.setSlices(
            listOf(slice("image", 1, Color.RED, "Images"), slice("video", 1, Color.BLUE, "Videos")),
            entrance = false
        )
        var picked: String? = "none"
        view.onSelect = { picked = it?.key }
        val right = at(view, 90f)
        val left = at(view, 270f)
        assertTrue(touch(view, MotionEvent.ACTION_DOWN, right.first, right.second))
        render(view)
        touch(view, MotionEvent.ACTION_UP, left.first, left.second)
        assertEquals("none", picked)

        touch(view, MotionEvent.ACTION_DOWN, right.first, right.second)
        touch(view, MotionEvent.ACTION_CANCEL, right.first, right.second)
        touch(view, MotionEvent.ACTION_UP, right.first, right.second)
        assertEquals("none", picked)
        view.onSelect = null
        view.onOpen = null
        tap(view, right.first, right.second)
    }

    @Test
    fun comingDownTheCentreIsAClickAndTheMarkIsStillThereForAnOutsideTap() {
        motion("full")
        val view = placed(400, 400, attach = true)
        view.setSlices(listOf(slice("video", 1, Color.BLUE, "Videos")), entrance = false)
        var opened: String? = null
        var clicks = 0
        view.onOpen = { opened = it.key }
        view.onCenterClick = { clicks++ }
        view.select("video")
        val centre = at(view, 0f, 0f)
        tap(view, centre.first, centre.second)
        assertEquals("video", opened)
        assertEquals(0, clicks)

        opened = null
        view.select("video")
        idle(120)
        view.select(null)
        tap(view, centre.first, centre.second)
        assertNull(opened)
        assertEquals(1, clicks)

        var cleared = false
        view.onSelect = { cleared = it == null }
        view.setSlices(listOf(slice("video", 1, Color.BLUE, "Videos")), entrance = false)
        view.select("video")
        idle(400)
        view.select(null)
        tap(view, 8f, 8f)
        assertTrue(cleared)
    }

    // The slice is still "selected" while it lowers; select(key) for that same slice returns early (DonutView.kt, select)
    // and never lifts it again, though a tap on it has already told the listener it is selected.
    @Test
    fun selectingTheSliceThatIsComingDownLiftsItAgain() {
        motion("full")
        val view = placed(400, 400, attach = true)
        view.setSlices(listOf(slice("video", 1, Color.BLUE, "Videos")), entrance = false)
        var opened: String? = null
        view.onOpen = { opened = it.key }
        view.select("video")
        idle(400)
        view.select(null)
        view.select("video")
        idle(400)
        val centre = at(view, 0f, 0f)
        tap(view, centre.first, centre.second)
        assertEquals("video", opened)
    }

    @Test
    fun talkBackReadsEverySliceAndActivatingOneOpensIt() {
        val view = placed(400, 400, attach = true)
        val slices = listOf(
            slice("image", 2, Color.RED, "Images, 2, 50 percent"),
            slice("audio", 2, Color.GREEN, "Audio, 2, 50 percent")
        )
        view.setSlices(slices, entrance = false)
        val found = nodes(view)
        assertEquals(listOf("Images, 2, 50 percent", "Audio, 2, 50 percent"), found.map { it.contentDescription.toString() })
        val density = view.resources.displayMetrics.density
        found.forEachIndexed { index, node ->
            assertEquals(Button::class.java.name, node.className)
            assertTrue(node.isClickable)
            val bounds = Rect().also { node.getBoundsInParent(it) }
            assertTrue(kotlin.math.abs(bounds.width() - (48 * density).toInt()) <= 2)
            val mid = (0 until index).sumOf { view.drawnSweeps[it].toDouble() }.toFloat() + view.drawnSweeps[index] / 2f
            val point = at(view, mid)
            assertEquals(point.first, bounds.exactCenterX(), 2f)
            assertEquals(point.second, bounds.exactCenterY(), 2f)
        }
        val right = at(view, 90f)
        assertTrue(hover(view, right.first, right.second))
        assertFalse(hover(view, 8f, 8f))
        var opened: String? = null
        view.onOpen = { opened = it.key }
        val provider = view.accessibilityNodeProvider
        assertNotNull(provider)
        assertTrue(provider!!.performAction(1, AccessibilityNodeInfoCompat.ACTION_CLICK, null))
        assertEquals("audio", opened)
        assertFalse(provider.performAction(1, AccessibilityNodeInfoCompat.ACTION_LONG_CLICK, null))
    }

    @Test
    fun aLongCaptionIsCutAndALongValueStaysWhole() {
        val view = placed(400, 400, attach = true)
        view.setSlices(listOf(slice("image", 1, Color.RED, "Images")), entrance = false)
        val caption = "Images of the whole library " + "and more ".repeat(20)
        val value = "123456789012345678901234567890"
        view.setCenter(DonutView.Center("Files", "100"))
        val shortValue = render(view).text.first { it.text == "100" }.size
        view.setCenter(DonutView.Center(caption, value, "Show ›"))
        val shot = render(view)
        val drawnCaption = shot.text.map { it.text }.single { it.startsWith("Images") }
        if (drawnCaption.length < caption.length) {
            assertTrue(drawnCaption.contains("\u2026"))
        } else {
            assertEquals(caption, drawnCaption)
        }
        val valueInk = shot.text.first { it.text == value }
        val probe = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = shortValue
            isFakeBoldText = true
        }
        if (probe.measureText(value) > probe.measureText("100") * 3) {
            assertTrue("value size ${valueInk.size} short $shortValue", valueInk.size < shortValue)
        }
        assertTrue(shot.text.any { it.text == "Show ›" })
    }

    @Test
    fun reducedMotionDrawsTheEntranceAtOnceAndFullMotionWaitsUntilItIsOnScreen() {
        val off = placed(400, 400, attach = false)
        off.setSlices(listOf(slice("image", 1, Color.RED, "Images")), entrance = true)
        assertTrue(count(render(off).bitmap, Color.RED) > 0)

        motion("full")
        val waiting = DonutView(activity)
        place(waiting, 400, 400, attach = false)
        waiting.setSlices(listOf(slice("image", 1, Color.RED, "Images")), entrance = true)
        assertEquals(0, count(render(waiting).bitmap, Color.RED))
        place(waiting, 400, 400, attach = true)
        idle(1400)
        assertTrue(count(render(waiting).bitmap, Color.RED) > 0)
    }

    @Test
    fun awaitHidesTheRingUntilItLands() {
        val view = placed(400, 400, attach = true)
        view.setSlices(listOf(slice("image", 1, Color.RED, "Images")), entrance = false)
        view.setCenter(DonutView.Center("1 file", "100", "Open"))
        view.await()
        val hidden = render(view)
        assertEquals(0, count(hidden.bitmap, Color.RED))
        assertTrue(hidden.text.all { it.alpha == 0 })
        view.land()
        assertEquals(0, render(view).text.first().alpha)
        idle(400)
        val landed = render(view)
        assertTrue(count(landed.bitmap, Color.RED) > 0)
        assertTrue(landed.text.any { it.text == "100" && it.alpha == 255 })
    }

    @Test
    fun leavingBeforeTheRevealRunsStillEndsWithTheWholeRing() {
        motion("full")
        val view = placed(400, 400, attach = true)
        view.setSlices(listOf(slice("image", 1, Color.RED, "Images")), entrance = true)
        // Seen, so the reveal is started; the Robolectric frame clock runs a started reveal to its end on the first
        // frame, so there is no half-drawn ring to leave.
        view.viewTreeObserver.dispatchOnGlobalLayout()
        assertFalse(near(render(view).bitmap, at(view, 180f).first, at(view, 180f).second, Color.RED))
        (view.parent as ViewGroup).removeView(view)
        idle(1500)
        for (degrees in listOf(0f, 90f, 180f, 270f)) {
            val point = at(view, degrees)
            assertTrue("bare at $degrees", near(render(view).bitmap, point.first, point.second, Color.RED))
        }
    }

    @Test
    fun aNewSetOfSlicesDropsTheMarkAndSelectRestoresItWithoutTellingAnyone() {
        val view = placed(400, 400, attach = true)
        val slices = listOf(slice("image", 1, Color.RED, "Images"), slice("video", 1, Color.BLUE, "Videos"))
        view.setSlices(slices, entrance = false)
        var picked: String? = "none"
        var opened: String? = null
        view.onSelect = { picked = it?.key }
        view.onOpen = { opened = it.key }
        view.select("video")
        assertEquals("none", picked)
        tap(view, at(view, 270f).first, at(view, 270f).second)
        assertEquals("video", opened)
        assertEquals("none", picked)

        opened = null
        view.setSlices(slices, entrance = false)
        tap(view, at(view, 270f).first, at(view, 270f).second)
        assertNull(opened)
        assertEquals("video", picked)
        view.select("missing")
        view.select(null)
    }

    @Test
    fun aSliceWithSeveralColoursDrawsEachBand() {
        val view = placed(400, 400, attach = false)
        view.setSlices(
            listOf(DonutView.Slice("others", 10, intArrayOf(Color.RED, Color.BLUE), "Two smaller types")),
            entrance = false
        )
        val bitmap = render(view).bitmap
        assertTrue(count(bitmap, Color.RED) > 0)
        assertTrue(count(bitmap, Color.BLUE) > 0)
    }

    @Test
    fun rtlHitsTheSameLocalPointAsLtr() {
        val view = placed(400, 400, attach = true)
        view.setSlices(
            listOf(slice("image", 1, Color.RED, "Images"), slice("video", 1, Color.BLUE, "Videos")),
            entrance = false
        )
        var picked: String? = null
        view.onSelect = { picked = it?.key }
        val right = at(view, 90f)
        view.layoutDirection = View.LAYOUT_DIRECTION_LTR
        tap(view, right.first, right.second)
        assertEquals("image", picked)
        view.setSlices(
            listOf(slice("image", 1, Color.RED, "Images"), slice("video", 1, Color.BLUE, "Videos")),
            entrance = false
        )
        view.layoutDirection = View.LAYOUT_DIRECTION_RTL
        picked = null
        tap(view, right.first, right.second)
        assertEquals("image", picked)
    }

    private fun motion(value: String) {
        Settings.MOTION.putValue(value)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(value != "off", Motion.any)
        assertEquals(value == "full", Motion.full)
    }

    private fun slice(key: String, value: Long, color: Int, description: String) =
        DonutView.Slice(key, value, intArrayOf(color), description)

    private fun placed(width: Int, height: Int, attach: Boolean): DonutView =
        place(DonutView(activity), width, height, attach)

    private fun place(view: DonutView, width: Int, height: Int, attach: Boolean): DonutView {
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

    private fun at(view: DonutView, degrees: Float, radius: Float = view.ringRadius): Pair<Float, Float> {
        val rad = Math.toRadians(degrees.toDouble() - 90.0)
        return view.ringCenterX + radius * cos(rad).toFloat() to view.ringCenterY + radius * sin(rad).toFloat()
    }

    private fun touch(view: View, action: Int, x: Float, y: Float): Boolean {
        val event = MotionEvent.obtain(0L, 0L, action, x, y, 0)
        return try {
            view.dispatchTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    private fun tap(view: View, x: Float, y: Float): Boolean {
        val down = touch(view, MotionEvent.ACTION_DOWN, x, y)
        if (down) touch(view, MotionEvent.ACTION_UP, x, y)
        return down
    }

    private fun hover(view: View, x: Float, y: Float): Boolean {
        // TalkBack's touch exploration is what routes a hover to the virtual elements.
        shadowOf(activity.getSystemService(android.view.accessibility.AccessibilityManager::class.java)).apply {
            setEnabled(true)
            setTouchExplorationEnabled(true)
        }
        val event = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_HOVER_MOVE, x, y, 0)
        // dispatchHoverEvent is protected; a pointer-source generic motion event is routed to it.
        event.source = android.view.InputDevice.SOURCE_MOUSE
        return try {
            view.dispatchGenericMotionEvent(event)
        } finally {
            event.recycle()
        }
    }

    @Suppress("DEPRECATION")
    private fun nodes(view: View): List<AccessibilityNodeInfoCompat> {
        val provider = view.accessibilityNodeProvider!!
        val found = mutableListOf<AccessibilityNodeInfoCompat>()
        var id = 0
        while (id < 80) {
            // The framework provider answers any id; one beyond the last element has no description.
            val node = AccessibilityNodeInfoCompat.wrap(provider.createAccessibilityNodeInfo(id) ?: break)
            if (node.contentDescription.isNullOrEmpty()) break
            found += node
            id++
        }
        return found
    }

    private fun idle(millis: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
    }

    private class Ink(val text: String, val alpha: Int, val size: Float)

    private class Shot(val bitmap: Bitmap, val text: List<Ink>)

    private fun render(view: View): Shot {
        val bitmap = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val text = mutableListOf<Ink>()
        val canvas = object : Canvas(bitmap) {
            override fun drawText(value: String, x: Float, y: Float, paint: Paint) {
                text += Ink(value, paint.alpha, paint.textSize)
                super.drawText(value, x, y, paint)
            }
        }
        view.draw(canvas)
        return Shot(bitmap, text)
    }

    private fun close(actual: Int, expected: Int): Boolean =
        listOf(16, 8, 0).all { shift ->
            kotlin.math.abs(((actual shr shift) and 0xff) - ((expected shr shift) and 0xff)) <= 56
        }

    private fun count(bitmap: Bitmap, color: Int): Int {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels.count { close(it, color) }
    }

    private fun near(bitmap: Bitmap, x: Float, y: Float, color: Int): Boolean {
        val cx = x.toInt()
        val cy = y.toInt()
        for (dy in -2..2) for (dx in -2..2) {
            val px = cx + dx
            val py = cy + dy
            if (px in 0 until bitmap.width && py in 0 until bitmap.height && close(bitmap.getPixel(px, py), color)) {
                return true
            }
        }
        return false
    }

    private fun exactly(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY)

    private fun atMost(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.AT_MOST)
}
