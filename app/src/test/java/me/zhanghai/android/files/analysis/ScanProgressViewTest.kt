/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.analysis

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import android.os.SystemClock
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import java.text.NumberFormat
import java.time.Duration
import kotlin.math.min
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.asFileSize
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.ui.Motion
import me.zhanghai.android.files.util.getQuantityString
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
import org.robolectric.shadows.ShadowSystemClock

/** The scan picture: what it says, what it draws, and how the numbers catch up when motion is on. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-rUS-w480dp-h800dp-mdpi")
class ScanProgressViewTest {
    private lateinit var controller: ActivityController<AppCompatActivity>
    private val activity: AppCompatActivity get() = controller.get()
    private val tick = ScanProgressView::class.java.getDeclaredMethod("tick").apply { isAccessible = true }
    private val folderSince = ScanProgressView::class.java.getDeclaredField("folderSince").apply { isAccessible = true }
    private val ticker = ScanProgressView::class.java.getDeclaredField("ticker").apply { isAccessible = true }
    private val lastFrame = ScanProgressView::class.java.getDeclaredField("lastFrame").apply { isAccessible = true }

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
    fun measuresToTheGivenSizeAndDrawsAtEachOfThem() {
        val view = ScanProgressView(activity)
        view.measure(exactly(480), exactly(320))
        assertEquals(480, view.measuredWidth)
        assertEquals(320, view.measuredHeight)
        view.measure(atMost(480), atMost(320))
        assertEquals(480, view.measuredWidth)
        assertEquals(320, view.measuredHeight)
        view.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        assertEquals(0, view.measuredWidth)

        view.setKindColors(intArrayOf(Color.RED))
        for (size in listOf(120 to 160, 400 to 520, 800 to 360)) {
            place(view, size.first, size.second, attach = false)
            view.reset()
            view.update(ScanProgress(12, 4096, kinds(4096), "DCIM"))
            val shot = render(view)
            assertEquals("12", shot.text.first().text)
            assertTrue(shot.bitmap.width == size.first && shot.bitmap.height == size.second)
        }
    }

    @Test
    fun nothingIsSaidUntilTheFirstUpdateAndAZeroSizeDrawIsBlank() {
        val view = ScanProgressView(activity)
        assertNull(view.contentDescription)
        val blank = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(blank))
        assertEquals(0, blank.getPixel(0, 0))
    }

    @Test
    fun descriptionNamesThePhaseTheCountAndTheSize() {
        val view = placed(400, 520)
        view.reset()
        assertNull(view.contentDescription)
        view.update(ScanProgress(1, 2048, kinds(2048), "DCIM/Camera"))
        assertEquals(described(1, 2048, comparing = false), view.contentDescription.toString())
        view.update(ScanProgress(2, 4096, kinds(4096), "DCIM/Camera"))
        assertEquals(described(2, 4096, comparing = false), view.contentDescription.toString())
        view.update(ScanProgress(2, 4096, kinds(4096), "DCIM/Camera", compared = 0.4f))
        assertEquals(described(2, 4096, comparing = true), view.contentDescription.toString())
    }

    @Test
    fun stillPictureDrawsTheCountTheWordsTheSizeThePhaseAndTheFolder() {
        val view = placed(400, 520)
        view.setKindColors(intArrayOf(Color.RED))
        view.reset()
        view.update(ScanProgress(1, 2048, kinds(2048), "DCIM/Camera"))
        val shot = render(view)
        assertEquals(
            listOf(
                "1",
                activity.resources.getQuantityText(R.plurals.analysis_scan_files, 1).toString(),
                2048L.asFileSize().formatHumanReadable(activity),
                activity.getString(R.string.analysis_scan_walking),
                "DCIM › Camera"
            ),
            shot.text.map { it.text }
        )
        assertTrue(shot.text.all { it.alpha == 255 })
        assertTrue(count(shot.bitmap, Color.RED) > 0)
    }

    @Test
    fun zeroFilesAndAnEmptyWalkStillDrawTheNumbers() {
        val view = placed(400, 520)
        view.setKindColors(intArrayOf(Color.RED, Color.BLUE))
        view.reset()
        view.update(ScanProgress(0, 0, LongArray(StorageInsights.KINDS.size), ""))
        val shot = render(view)
        assertEquals("0", shot.text.first().text)
        assertEquals(activity.resources.getQuantityText(R.plurals.analysis_scan_files, 0).toString(), shot.text[1].text)
        assertEquals(0L.asFileSize().formatHumanReadable(activity), shot.text[2].text)
        assertFalse(shot.text.any { it.text.contains("›") })
        assertEquals(0, count(shot.bitmap, Color.RED))
    }

    @Test
    fun slicesFollowTheBytesAndAShortColourListDoesNotCrash() {
        val view = placed(400, 520)
        view.setKindColors(intArrayOf(Color.RED))
        view.reset()
        view.update(ScanProgress(4, 400, kinds(100, 300), "DCIM"))
        val oneColour = render(view)
        assertTrue(count(oneColour.bitmap, Color.RED) > 0)

        view.setKindColors(intArrayOf(Color.RED, Color.BLUE, Color.GREEN, Color.YELLOW, Color.CYAN, Color.MAGENTA, Color.WHITE))
        view.reset()
        view.update(ScanProgress(4, 400, kinds(100, 300), "DCIM"))
        val shot = render(view)
        val red = count(shot.bitmap, Color.RED)
        val blue = count(shot.bitmap, Color.BLUE)
        assertTrue("red $red blue $blue", red > 0 && blue > red * 2)
    }

    @Test
    fun withMotionOffANewTotalIsOnScreenAtOnceAndAnEmptyFolderKeepsTheOldName() {
        val view = placed(400, 520)
        view.reset()
        view.update(ScanProgress(3, 100, kinds(100), "Alpha"))
        view.update(ScanProgress(8000, 9_000_000, kinds(9_000_000), ""))
        val shot = render(view)
        assertEquals(NumberFormat.getIntegerInstance().format(8000), shot.text.first().text)
        assertTrue(shot.text.any { it.text == "Alpha" })
        view.update(ScanProgress(8000, 9_000_000, kinds(9_000_000), "Beta"))
        assertTrue(render(view).text.any { it.text == "Beta" })
        assertFalse(render(view).text.any { it.text == "Alpha" })
    }

    @Test
    fun comparingReplacesTheFolderLineWithTheOverallPercent() {
        val view = placed(400, 520)
        view.reset()
        view.update(ScanProgress(6, 1000, kinds(1000), "Download/apks", compared = 1f))
        val shot = render(view)
        assertTrue(shot.text.any { it.text == activity.getString(R.string.analysis_scan_comparing) })
        assertFalse(shot.text.any { it.text == activity.getString(R.string.analysis_scan_walking) })
        assertFalse(shot.text.any { it.text.contains("Download") })
        assertTrue(shot.text.any { it.text == NumberFormat.getPercentInstance().format(1.0) })
    }

    @Test
    fun aVeryLongFolderIsCutFromTheStartAndAShortNumberKeepsItsSize() {
        val wide = placed(400, 520)
        wide.reset()
        wide.update(ScanProgress(3, 10, kinds(10), "DCIM"))
        val fullSize = render(wide).text.first { it.text == "3" }.size
        assertTrue(fullSize > 30f)

        val folder = "storage/" + "very-long-directory/".repeat(30) + "Camera"
        wide.update(ScanProgress(3, 10, kinds(10), folder))
        val line = render(wide).text.map { it.text }.single { it.contains("Camera") }
        val raw = folder.replace("/", " › ")
        val folderPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 13f, wide.resources.displayMetrics
            )
        }
        if (folderPaint.measureText(raw) > wide.width - 48 * wide.resources.displayMetrics.density) {
            assertTrue(line.length < raw.length)
            assertTrue(line.endsWith("Camera"))
            assertTrue(line.contains("\u2026"))
        } else {
            assertEquals(raw, line)
        }

        val narrow = placed(120, 160)
        narrow.reset()
        val billion = 1_000_000_000
        val formatted = NumberFormat.getIntegerInstance().format(billion)
        narrow.update(ScanProgress(billion, 10, kinds(10), "DCIM"))
        val count = render(narrow).text.first { it.text == formatted }
        val digits = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fullSize
            isFakeBoldText = true
        }
        if (digits.measureText(formatted) > digits.measureText("3") * 4) {
            assertTrue("size ${count.size} full $fullSize", count.size < fullSize)
        }
        assertEquals(formatted, count.text)
    }

    @Test
    fun withMotionOnThePictureCountsUpWhileTalkBackAlreadyHasTheNewTotal() {
        motion("full")
        val view = placed(400, 520)
        view.reset()
        view.update(ScanProgress(3, 100, kinds(100), "Alpha"))
        tick(view)
        repeat(10) { tick(view, 50) }
        assertEquals("3", render(view).text.first().text)

        view.update(ScanProgress(8000, 5_000_000, kinds(5_000_000), "Alpha"))
        assertEquals(described(8000, 5_000_000, comparing = false), view.contentDescription.toString())
        assertEquals("3", render(view).text.first().text)
        repeat(32) { tick(view, 50) }
        assertEquals(NumberFormat.getIntegerInstance().format(8000), render(view).text.first().text)
        assertEquals(5_000_000L.asFileSize().formatHumanReadable(activity), render(view).text[2].text)
    }

    @Test
    fun thePhaseStaysOnTheWalkUntilTheCountArrivesThenTheDuplicateArcTakesOver() {
        motion("full")
        val view = placed(400, 520)
        view.reset()
        view.update(ScanProgress(4, 100, kinds(100), "Alpha"))
        tick(view)
        repeat(10) { tick(view, 50) }
        view.update(ScanProgress(4, 100, kinds(100), "Alpha", compared = 0.4f))
        assertEquals(described(4, 100, comparing = true), view.contentDescription.toString())
        assertTrue(render(view).text.any { it.text == activity.getString(R.string.analysis_scan_walking) })
        repeat(30) { tick(view, 50) }
        val shot = render(view)
        val percent = NumberFormat.getPercentInstance().format(AnalysisProgress.comparing(0.4f).toDouble())
        assertTrue(shot.text.any { it.text == activity.getString(R.string.analysis_scan_comparing) })
        assertTrue(shot.text.joinToString { it.text }, shot.text.any { it.text == percent })
    }

    @Test
    fun aFolderNameStaysLongEnoughToReadAndThenTheNextOneFadesIn() {
        motion("full")
        val view = placed(400, 520)
        view.reset()
        view.update(ScanProgress(2, 10, kinds(10), "Alpha"))
        tick(view)
        repeat(10) { tick(view, 50) }
        assertTrue(render(view).text.any { it.text == "Alpha" })

        view.update(ScanProgress(2, 10, kinds(10), "Beta"))
        folderSince.setLong(view, SystemClock.uptimeMillis())
        tick(view, 40)
        val held = render(view).text.map { it.text }
        assertTrue(held.any { it == "Alpha" })
        assertFalse(held.any { it == "Beta" })

        folderSince.setLong(view, SystemClock.uptimeMillis() - 500)
        repeat(8) { tick(view, 50) }
        val faded = render(view).text.map { it.text }
        assertTrue(faded.any { it == "Beta" })
        assertFalse(faded.any { it == "Alpha" })
    }

    @Test
    fun hidingThePicturePausesTheCountAndShowingItLetsTheCountFinish() {
        motion("full")
        val view = placed(400, 520, attach = true)
        view.reset()
        view.update(ScanProgress(3, 2048, kinds(2048), "DCIM"))
        run(view, 500)
        view.update(ScanProgress(8000, 2048, kinds(2048), "DCIM"))
        assertEquals("3", render(view).text.first().text)
        view.visibility = View.GONE
        view.onVisibilityAggregated(false)
        assertFalse(tickerStarted(view))
        idle(1200)
        assertEquals("3", render(view).text.first().text)
        view.visibility = View.VISIBLE
        view.onVisibilityAggregated(true)
        assertTrue(tickerStarted(view))
        run(view, 2500)
        assertEquals(NumberFormat.getIntegerInstance().format(8000), render(view).text.first().text)
    }

    @Test
    fun thePictureStaysUpForTheMinimumTimeAndMotionOffSkipsThatWait() {
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        motion("full")
        val view = placed(400, 520)
        assertEquals(0L, view.remaining)
        view.reset()
        assertEquals(1100L, view.remaining)
        ShadowSystemClock.advanceBy(Duration.ofMillis(1100))
        assertEquals(0L, view.remaining)

        motion("off")
        view.reset()
        assertEquals(0L, view.remaining)
    }

    @Test
    fun finishIntoLandsOnTheChartRingAndALaterUpdateIsIgnoredUntilReset() {
        val view = placed(400, 520)
        view.setKindColors(intArrayOf(Color.GREEN))
        view.reset()
        view.update(ScanProgress(5, 500, kinds(500), "DCIM"))
        val before = render(view)
        val old = ringPoint(view, morph = 0f)
        assertTrue(near(before.bitmap, old.first, old.second, Color.GREEN))
        assertEquals(described(5, 500, comparing = false), view.contentDescription.toString())

        var ended = false
        val slots = StorageInsights.KINDS.size + 1
        val sweeps = FloatArray(slots).also { it[0] = 360f }
        val colors = Array(slots) { intArrayOf(Color.GREEN) }
        view.finishInto(24f, 490f, 16f, 12f, sweeps, colors) { ended = true }
        view.update(ScanProgress(90, 9, kinds(9), "Other"))
        assertFalse(ended)
        assertEquals(described(5, 500, comparing = false), view.contentDescription.toString())
        idle(800)
        assertTrue(ended)
        val after = render(view)
        assertTrue(near(after.bitmap, 24f, 490f - 16f, Color.GREEN))
        assertFalse(near(after.bitmap, old.first, old.second, Color.GREEN))
        assertTrue(after.text.all { it.alpha == 0 })
        view.update(ScanProgress(90, 9, kinds(9), "Other"))
        assertEquals(described(5, 500, comparing = false), view.contentDescription.toString())
    }

    @Test
    fun leavingTheWindowCancelsTheFlight() {
        val view = placed(400, 520, attach = true)
        view.reset()
        view.update(ScanProgress(1, 1, kinds(1), "DCIM"))
        var ended = false
        val slots = StorageInsights.KINDS.size + 1
        view.finishInto(20f, 20f, 10f, 8f, FloatArray(slots), Array(slots) { intArrayOf(Color.RED) }) { ended = true }
        (view.parent as ViewGroup).removeView(view)
        idle(900)
        assertFalse(ended)
    }

    @Test
    fun rtlKeepsTheNumbersCentred() {
        val view = placed(400, 520)
        view.layoutDirection = View.LAYOUT_DIRECTION_RTL
        view.reset()
        view.update(ScanProgress(7, 100, kinds(100), "DCIM/Camera"))
        val shot = render(view)
        assertTrue(shot.text.all { kotlin.math.abs(it.x - view.width / 2f) < 1f })
        assertEquals(described(7, 100, comparing = false), view.contentDescription.toString())
        assertTrue(shot.text.any { it.text == "DCIM › Camera" })
    }

    @Test
    fun subtleAndFullBothDrawTheNumbers() {
        motion("subtle")
        val subtle = placed(400, 520, attach = true)
        subtle.setKindColors(intArrayOf(Color.RED))
        subtle.reset()
        subtle.update(ScanProgress(6, 600, kinds(600), "DCIM"))
        run(subtle, 400)
        // Kept from now: once attached, the view's own ticker adds real-time frames in every later idle, and drawn
        // again under "full" it would show the halo and particles too.
        val subtleShot = render(subtle)
        assertEquals("6", subtleShot.text.first().text)
        assertTrue(count(subtleShot.bitmap, Color.RED) > 0)

        motion("full")
        val full = placed(400, 520, attach = true)
        full.setKindColors(intArrayOf(Color.RED))
        full.reset()
        full.update(ScanProgress(6, 600, kinds(600), "DCIM"))
        run(full, 300)
        assertEquals("6", render(full).text.first().text)
        assertTrue(count(render(full).bitmap, Color.RED) > 0)
        assertTrue(painted(render(full).bitmap) >= painted(subtleShot.bitmap))
    }

    private fun motion(value: String) {
        Settings.MOTION.putValue(value)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(value != "off", Motion.any)
        assertEquals(value == "full", Motion.full)
    }

    private fun placed(width: Int, height: Int, attach: Boolean = false): ScanProgressView =
        place(ScanProgressView(activity), width, height, attach)

    private fun place(view: ScanProgressView, width: Int, height: Int, attach: Boolean): ScanProgressView {
        (view.parent as? ViewGroup)?.removeView(view)
        if (!attach) {
            view.measure(exactly(width), exactly(height))
            view.layout(0, 0, width, height)
            return view
        }
        val content = activity.findViewById<FrameLayout>(android.R.id.content)
        content.addView(view, FrameLayout.LayoutParams(width, height))
        val decor = activity.window.decorView
        decor.measure(exactly(480), exactly(800))
        decor.layout(0, 0, 480, 800)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(width, view.width)
        assertEquals(height, view.height)
        assertTrue(view.getGlobalVisibleRect(android.graphics.Rect()))
        return view
    }

    /** One frame of the picture. The first call only starts the clock; [advanceMillis] is the gap after that. */
    // The view measures a frame's length with System.nanoTime, which Robolectric's clock does not move: say how long
    // the frame was by setting the time of the one before it.
    private fun tick(view: ScanProgressView, advanceMillis: Long = 0) {
        if (advanceMillis > 0) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(advanceMillis))
            lastFrame.setLong(view, System.nanoTime() - advanceMillis * 1_000_000L)
        }
        tick.invoke(view)
    }

    // [millis] of frames of 50 ms, driven by hand: the Robolectric frame clock is no use for the view's own ticker.
    private fun run(view: ScanProgressView, millis: Long) {
        repeat((millis / 50).toInt()) { tick(view, 50) }
    }

    private fun tickerStarted(view: ScanProgressView): Boolean =
        (ticker.get(view) as android.animation.ValueAnimator).isStarted

    private fun idle(millis: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
    }

    private fun kinds(first: Long, second: Long = 0): LongArray =
        LongArray(StorageInsights.KINDS.size).also {
            it[0] = first
            it[1] = second
        }

    private fun described(files: Int, bytes: Long, comparing: Boolean): String {
        val phase = activity.getString(
            if (comparing) R.string.analysis_scan_comparing else R.string.analysis_scan_walking
        )
        return "$phase, ${activity.getQuantityString(R.plurals.analysis_file_count, files, files)}, " +
            bytes.asFileSize().formatHumanReadable(activity)
    }

    private fun ringPoint(view: View, morph: Float): Pair<Float, Float> {
        val density = view.resources.displayMetrics.density
        val radius = min(min(view.width, view.height) * 0.27f, 132f * density * 1.7f)
        return view.width / 2f to view.height * 0.42f - radius * (1f - morph)
    }

    private class Ink(val text: String, val x: Float, val size: Float, val alpha: Int)

    private class Shot(val bitmap: Bitmap, val text: List<Ink>)

    private fun render(view: View): Shot {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val text = mutableListOf<Ink>()
        val canvas = object : Canvas(bitmap) {
            override fun drawText(value: String, x: Float, y: Float, paint: Paint) {
                text += Ink(value, x, paint.textSize, paint.alpha)
                super.drawText(value, x, y, paint)
            }
        }
        view.draw(canvas)
        return Shot(bitmap, text)
    }

    private fun close(actual: Int, expected: Int, tolerance: Int): Boolean =
        listOf(16, 8, 0).all { shift ->
            kotlin.math.abs(((actual shr shift) and 0xff) - ((expected shr shift) and 0xff)) <= tolerance
        }

    private fun count(bitmap: Bitmap, color: Int): Int {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels.count { close(it, color, 48) }
    }

    private fun painted(bitmap: Bitmap): Int {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels.count { Color.alpha(it) > 0 }
    }

    private fun near(bitmap: Bitmap, x: Float, y: Float, color: Int): Boolean {
        val cx = x.toInt()
        val cy = y.toInt()
        for (dy in -3..3) for (dx in -3..3) {
            val px = cx + dx
            val py = cy + dy
            if (px in 0 until bitmap.width && py in 0 until bitmap.height && close(bitmap.getPixel(px, py), color, 60)) {
                return true
            }
        }
        return false
    }

    private fun exactly(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY)

    private fun atMost(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.AT_MOST)
}
