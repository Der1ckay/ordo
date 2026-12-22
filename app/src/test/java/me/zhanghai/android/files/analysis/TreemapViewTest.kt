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
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import java.time.Duration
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

/** The folder map: tiles, labels, TalkBack, and which tap selects or opens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-rUS-w480dp-h800dp-mdpi")
class TreemapViewTest {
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
    fun measuresToTheSpecAndTheTilesFollowTheSize() {
        val view = TreemapView(activity)
        view.measure(exactly(240), exactly(160))
        assertEquals(240, view.measuredWidth)
        assertEquals(160, view.measuredHeight)
        view.measure(atMost(240), atMost(160))
        assertEquals(240, view.measuredWidth)
        assertEquals(160, view.measuredHeight)
        view.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        assertEquals(0, view.measuredWidth)

        val tile = item("alpha", 1f, "Alpha", "1 MB", 1f, "Alpha, 1 MB")
        var previous = 0
        for ((width, height) in listOf(120 to 80, 280 to 180, 400 to 260)) {
            place(view, width, height, attach = true)
            view.setItems(listOf(tile), entrance = false)
            render(view)
            val node = nodes(view).single()
            val bounds = bounds(node)
            assertEquals(width, bounds.width())
            assertEquals(height, bounds.height())
            assertTrue(bounds.width() != previous)
            previous = bounds.width()
        }
    }

    @Test
    fun oneTileFillsTheMapAndTheSecondTapOpensIt() {
        val view = placed(360, 240, attach = true)
        val tile = item("photos", 1f, "Photos", "12 MB", 1f, "Photos, 12 MB")
        view.setItems(listOf(tile), entrance = false)
        val bounds = bounds(nodes(view).single())
        assertEquals(view.width, bounds.width())
        assertEquals(view.height, bounds.height())

        var picked: String? = "none"
        var opened: String? = null
        view.onSelect = { picked = it?.key }
        view.onOpen = { opened = it.key }
        val x = bounds.exactCenterX()
        val y = bounds.exactCenterY()
        assertTrue(touch(view, MotionEvent.ACTION_DOWN, x, y))
        render(view)
        assertEquals("none", picked)
        touch(view, MotionEvent.ACTION_UP, x, y)
        assertEquals("photos", picked)
        assertNull(opened)
        tap(view, x, y)
        assertEquals("photos", opened)
    }

    @Test
    fun manyTilesCoverTheMapAndEachCenterSelectsItsFolder() {
        val view = placed(360, 360, attach = true)
        val items = listOf(40f, 22f, 14f, 10f, 8f, 6f).mapIndexed { index, area ->
            item("f$index", area, "Folder $index", "${index + 1} MB", area, "Folder $index, ${index + 1} MB")
        }
        view.setItems(items, entrance = false)
        val found = nodes(view)
        assertEquals(items.size, found.size)
        var area = 0
        val centers = mutableSetOf<Pair<Int, Int>>()
        found.forEach { node ->
            val rect = bounds(node)
            area += rect.width() * rect.height()
            centers += rect.exactCenterX().toInt() to rect.exactCenterY().toInt()
            assertTrue(rect.left >= -1 && rect.top >= -1)
            assertTrue(rect.right <= view.width + 1 && rect.bottom <= view.height + 1)
            assertTrue(rect.width() > 0 && rect.height() > 0)
        }
        assertEquals(found.size, centers.size)
        val whole = view.width * view.height
        assertTrue("covered $area of $whole", kotlin.math.abs(area - whole) < whole * 0.05)

        var picked: String? = null
        var opened: String? = null
        view.onSelect = { picked = it?.key }
        view.onOpen = { opened = it.key }
        found.forEachIndexed { index, node ->
            val rect = bounds(node)
            picked = null
            opened = null
            tap(view, rect.exactCenterX(), rect.exactCenterY())
            assertEquals("tile $index $rect", items[index].key, picked)
            assertNull(opened)
        }
        val last = bounds(found.last())
        opened = null
        tap(view, last.exactCenterX(), last.exactCenterY())
        assertEquals(items.last().key, opened)
    }

    @Test
    fun anEmptyMapConsumesTheTouchAndHasNoTalkBackItems() {
        val view = placed(300, 200, attach = true)
        var picked = 0
        var opened = 0
        view.onSelect = { picked++ }
        view.onOpen = { opened++ }
        view.setItems(emptyList(), entrance = false)
        assertTrue(tap(view, 20f, 20f))
        assertEquals(0, picked)
        assertEquals(0, opened)
        assertTrue(nodes(view).isEmpty())
        render(view)
    }

    @Test
    fun aZeroAreaMapDoesNotHangAndConsumesTheTouch() {
        val view = placed(300, 200, attach = true)
        view.setItems(
            listOf(
                item("none", 0f, "Empty", "0", 1f, "Empty folder, nothing in it"),
                item("also", 0f, "Also", "0", 1f, "Also empty")
            ),
            entrance = false
        )
        render(view)
        var picked: String? = "none"
        view.onSelect = { picked = it?.key }
        assertTrue(tap(view, 10f, 10f))
        assertEquals("none", picked)
    }

    // The app never hands the map a zero area (AnalysisChart.extents keeps a minimum); with one, the tiles are NaN.
    @Test
    fun aZeroAreaFolderStillHasADescription() {
        val view = placed(300, 200, attach = true)
        view.setItems(
            listOf(
                item("none", 0f, "Empty", "0", 1f, "Empty folder, nothing in it"),
                item("also", 0f, "Also", "0", 1f, "Also empty")
            ),
            entrance = false
        )
        val provider = view.accessibilityNodeProvider!!
        val first = provider.createAccessibilityNodeInfo(0)
        assertNotNull(first)
        assertEquals("Empty folder, nothing in it", first!!.contentDescription?.toString())
    }

    @Test
    fun talkBackReadsTheDescriptionAndActivatingOpensWithoutSelecting() {
        val view = placed(360, 240, attach = true)
        val long = "Pictures, twelve megabytes, " + "detail ".repeat(30)
        view.setItems(
            listOf(
                item("photos", 3f, "Photos", "12 MB", 0.6f, long),
                item("music", 1f, "Music", "1 MB", 0.2f, "Music, one megabyte")
            ),
            entrance = false
        )
        val found = nodes(view)
        assertEquals(listOf(long, "Music, one megabyte"), found.map { it.contentDescription?.toString() })
        found.forEach { node ->
            assertEquals(Button::class.java.name, node.className)
            assertTrue(node.isClickable)
            val rect = bounds(node)
            assertTrue(rect.width() > 0 && rect.height() > 0)
            assertTrue(rect.left >= -1 && rect.top >= -1)
            assertTrue(rect.right <= view.width + 1 && rect.bottom <= view.height + 1)
        }
        var picked: String? = "none"
        var opened: String? = null
        view.onSelect = { picked = it?.key }
        view.onOpen = { opened = it.key }
        val provider = view.accessibilityNodeProvider!!
        assertTrue(provider.performAction(1, AccessibilityNodeInfoCompat.ACTION_CLICK, null))
        assertEquals("music", opened)
        assertEquals("none", picked)
        assertFalse(provider.performAction(1, AccessibilityNodeInfoCompat.ACTION_LONG_CLICK, null))
        opened = null
        assertTrue(provider.performAction(8, AccessibilityNodeInfoCompat.ACTION_CLICK, null))
        assertNull(opened)
        val center = bounds(found[0])
        assertTrue(hover(view, center.exactCenterX(), center.exactCenterY()))
    }

    @Test
    fun aDragACancelAndAMissingActionDoNotOpen() {
        val view = placed(360, 240, attach = true)
        view.setItems(
            listOf(item("left", 2f, "Left", "2"), item("right", 1f, "Right", "1")),
            entrance = false
        )
        val found = nodes(view)
        val left = bounds(found[0])
        val right = bounds(found[1])
        var picked: String? = "none"
        var opened: String? = null
        view.onSelect = { picked = it?.key }
        view.onOpen = { opened = it.key }
        touch(view, MotionEvent.ACTION_DOWN, left.exactCenterX(), left.exactCenterY())
        touch(view, MotionEvent.ACTION_UP, right.exactCenterX(), right.exactCenterY())
        assertEquals("none", picked)
        assertNull(opened)

        touch(view, MotionEvent.ACTION_DOWN, left.exactCenterX(), left.exactCenterY())
        touch(view, MotionEvent.ACTION_CANCEL, left.exactCenterX(), left.exactCenterY())
        touch(view, MotionEvent.ACTION_UP, left.exactCenterX(), left.exactCenterY())
        assertEquals("none", picked)
        assertNull(opened)
        view.onSelect = null
        view.onOpen = null
        tap(view, left.exactCenterX(), left.exactCenterY())
    }

    @Test
    fun selectRestoresTheMarkWithoutTellingAnyoneAndANewSetDropsIt() {
        val view = placed(360, 240, attach = true)
        val tiles = listOf(item("photos", 2f, "Photos", "2"), item("music", 1f, "Music", "1"))
        view.setItems(tiles, entrance = false)
        val photos = bounds(nodes(view)[0])
        var picked: String? = "none"
        var opened: String? = null
        view.onSelect = { picked = it?.key }
        view.onOpen = { opened = it.key }
        view.select("photos")
        assertEquals("none", picked)
        tap(view, photos.exactCenterX(), photos.exactCenterY())
        assertEquals("photos", opened)
        assertEquals("none", picked)

        opened = null
        view.select("missing")
        tap(view, photos.exactCenterX(), photos.exactCenterY())
        assertNull(opened)
        assertEquals("photos", picked)

        picked = "none"
        opened = null
        view.select(null)
        tap(view, photos.exactCenterX(), photos.exactCenterY())
        assertNull(opened)
        assertEquals("photos", picked)

        view.select("photos")
        view.setItems(tiles, entrance = false)
        picked = "none"
        opened = null
        val again = bounds(nodes(view)[0])
        tap(view, again.exactCenterX(), again.exactCenterY())
        assertNull(opened)
        assertEquals("photos", picked)
    }

    @Test
    fun labelsFollowTheRoomOnTheTile() {
        val density = activity.resources.displayMetrics.density
        val large = placed(400, 280, attach = false)
        val description = "Photos, twelve megabytes, half the disk"
        large.setItems(listOf(item("photos", 1f, "Photos", "12 MB", 1f, description)), entrance = false)
        val largeText = render(large).text
        assertTrue(largeText.any { it.text == "Photos" && it.alpha == 255 })
        assertTrue(largeText.any { it.text == "12 MB" })
        assertFalse(largeText.any { it.text == description })

        val tiny = placed((32 * density).toInt().coerceAtLeast(8), (32 * density).toInt().coerceAtLeast(8), false)
        tiny.setItems(listOf(item("photos", 1f, "Photos", "12 MB", 1f, description)), entrance = false)
        assertTrue(render(tiny).text.isEmpty())

        val word = "A".repeat(180)
        val narrow = placed((160 * density).toInt(), (100 * density).toInt(), false)
        narrow.setItems(listOf(item("word", 1f, word, "1", 1f, word)), entrance = false)
        val wordText = render(narrow).text.map { it.text }.single { it.startsWith("A") }
        val title = textPaint(13f, bold = true)
        val inner = narrow.width - 19 * density
        if (title.measureText(word) > inner) {
            assertTrue(wordText.length < word.length)
            assertTrue(wordText.contains("\u2026"))
        } else {
            assertEquals(word, wordText)
        }

        val spaced = "Alpha Beta Gamma Delta Epsilon Zeta Eta Theta"
        val tall = placed((140 * density).toInt(), (240 * density).toInt(), false)
        tall.setItems(listOf(item("spaced", 1f, spaced, "4 GB", 1f, spaced)), entrance = false)
        val lines = render(tall).text.map { it.text }
        val innerWidth = tall.width - 19 * density
        val innerHeight = tall.height - 19 * density
        val line = title.descent() - title.ascent()
        if (title.measureText(spaced) > innerWidth && innerHeight >= 2 * line) {
            assertFalse(lines.contains(spaced))
            assertTrue(lines.any { it == "Alpha" || it.startsWith("Alpha ") })
        } else {
            assertTrue(lines.any { it == spaced || it.startsWith("Alpha") })
        }
        val detail = textPaint(12f, bold = false)
        if (detail.measureText("4 GB") <= innerWidth && innerHeight >= 2 * line + detail.descent() - detail.ascent()) {
            assertTrue(lines.contains("4 GB"))
        }

        val huge = "Name ".repeat(80)
        tall.setItems(listOf(item("huge", 1f, huge, huge, 1f, huge)), entrance = false)
        render(tall)
    }

    @Test
    fun reducedMotionDrawsAtOnceAndFullMotionWaitsUntilItIsOnScreen() {
        val off = placed(300, 200, attach = false)
        off.setItems(listOf(item("alpha", 1f, "Alpha", "1")), entrance = true)
        assertTrue(painted(render(off).bitmap) > 1000)

        motion("full")
        val waiting = TreemapView(activity)
        place(waiting, 300, 200, attach = false)
        waiting.setItems(listOf(item("alpha", 1f, "Alpha", "1")), entrance = true)
        assertEquals(0, painted(render(waiting).bitmap))
        place(waiting, 300, 200, attach = true)
        idle(1200)
        assertTrue(painted(render(waiting).bitmap) > 1000)
    }

    @Test
    fun leavingBeforeTheEntranceRunsStillEndsWithTheTilesFilled() {
        motion("full")
        val view = placed(300, 200, attach = true)
        view.setItems(listOf(item("alpha", 1f, "Alpha", "1")), entrance = true)
        // Seen, so the entrance is started; the Robolectric frame clock runs a started entrance to its end on the
        // first frame, so there is no half-grown state to leave in.
        view.viewTreeObserver.dispatchOnGlobalLayout()
        assertEquals(0, Color.alpha(render(view).bitmap.getPixel(150, 100)))
        (view.parent as ViewGroup).removeView(view)
        idle(1500)
        val done = Color.alpha(render(view).bitmap.getPixel(150, 100))
        assertTrue("alpha $done", done > 200)
    }

    @Test
    fun rtlHitsTheSameTileAtTheSameLocalPoint() {
        val view = placed(360, 240, attach = true)
        val tiles = listOf(item("left", 70f, "Left", "7"), item("right", 30f, "Right", "3"))
        view.layoutDirection = View.LAYOUT_DIRECTION_LTR
        view.setItems(tiles, entrance = false)
        val ltr = nodes(view).map { bounds(it) }
        var picked: String? = null
        view.onSelect = { picked = it?.key }
        tap(view, ltr[0].exactCenterX(), ltr[0].exactCenterY())
        assertEquals("left", picked)

        view.setItems(tiles, entrance = false)
        view.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val rtl = nodes(view).map { bounds(it) }
        assertEquals(ltr, rtl)
        picked = null
        tap(view, ltr[0].exactCenterX(), ltr[0].exactCenterY())
        assertEquals("left", picked)
    }

    private fun motion(value: String) {
        Settings.MOTION.putValue(value)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(value != "off", Motion.any)
        assertEquals(value == "full", Motion.full)
    }

    private fun item(
        key: String, area: Float, label: String = key, detail: String = "", share: Float = area,
        description: String = "$label, $detail"
    ) = TreemapView.Item(key, label, detail, area, share, description)

    private fun placed(width: Int, height: Int, attach: Boolean): TreemapView =
        place(TreemapView(activity), width, height, attach)

    private fun place(view: TreemapView, width: Int, height: Int, attach: Boolean): TreemapView {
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

    @Suppress("DEPRECATION")
    private fun bounds(node: AccessibilityNodeInfoCompat): Rect = Rect().also { node.getBoundsInParent(it) }

    private fun idle(millis: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
    }

    private fun textPaint(sp: Float, bold: Boolean) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, activity.resources.displayMetrics)
        isFakeBoldText = bold
    }

    private class Ink(val text: String, val alpha: Int)

    private class Shot(val bitmap: Bitmap, val text: List<Ink>)

    private fun render(view: View): Shot {
        val bitmap = Bitmap.createBitmap(
            view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888
        )
        val text = mutableListOf<Ink>()
        val canvas = object : Canvas(bitmap) {
            override fun drawText(value: String, x: Float, y: Float, paint: Paint) {
                text += Ink(value, paint.alpha)
                super.drawText(value, x, y, paint)
            }
        }
        view.draw(canvas)
        return Shot(bitmap, text)
    }

    private fun painted(bitmap: Bitmap): Int {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels.count { Color.alpha(it) > 0 }
    }

    private fun exactly(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY)

    private fun atMost(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.AT_MOST)
}
