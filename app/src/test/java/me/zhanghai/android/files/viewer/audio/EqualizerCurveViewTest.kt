/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.audio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import java.time.Duration
import me.zhanghai.android.files.R
import me.zhanghai.android.files.player.AudioSettings
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

/**
 * The equalizer curve: a handle moves only after a hold, so a scroll or a tap never changes the sound; TalkBack steps
 * each band; a disabled curve ignores both; the drawing follows the gains.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-rUS-w480dp-h800dp-mdpi")
class EqualizerCurveViewTest {
    private lateinit var controller: ActivityController<AppCompatActivity>
    private lateinit var view: EqualizerCurveView
    private val changes = mutableListOf<Pair<Int, Float>>()

    @Before
    fun setUp() {
        useRobolectricApplication()
        Settings.MOTION.putValue("off")
        shadowOf(Looper.getMainLooper()).idle()
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles)
        controller.setup()
        view = EqualizerCurveView(controller.get())
        view.onGainChanged = { band, gain -> changes += band to gain }
        controller.get().setContentView(FrameLayout(controller.get()).apply { addView(view, 400, 200) })
        view.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, 400, 200)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        Settings.MOTION.putValue("full")
        controller.pause().stop().destroy()
    }

    private var downTime = 0L

    private fun touch(action: Int, x: Float, y: Float) {
        if (action == MotionEvent.ACTION_DOWN) downTime = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
        view.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun hold(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    // The first band sits 48 px right of the left edge (34 dp grid labels, 14 dp inset), the plot runs 14..174 px.
    private val firstBandX = 48f

    @Test
    fun aHoldThenDragSetsTheBandAndTheTopIsTheMaximum() {
        touch(MotionEvent.ACTION_DOWN, firstBandX, 94f)
        hold(200)
        touch(MotionEvent.ACTION_MOVE, firstBandX, 14f)
        touch(MotionEvent.ACTION_UP, firstBandX, 14f)
        assertEquals(AudioSettings.MAX_GAIN_DB, view.gainsDb[0])
        assertEquals(0 to AudioSettings.MAX_GAIN_DB, changes.last())
        assertTrue(view.gainsDb.drop(1).all { it == 0f })
    }

    @Test
    fun aQuickSwipeChangesNothing() {
        // The sheet scrolls under a finger that does not hold first.
        touch(MotionEvent.ACTION_DOWN, firstBandX, 94f)
        touch(MotionEvent.ACTION_MOVE, firstBandX, 14f)
        touch(MotionEvent.ACTION_UP, firstBandX, 14f)
        assertTrue(changes.isEmpty())
        assertTrue(view.gainsDb.all { it == 0f })
    }

    @Test
    fun aCancelledGestureKeepsWhatWasDraggedAndEndsTheDrag() {
        touch(MotionEvent.ACTION_DOWN, 386f, 94f)
        hold(200)
        touch(MotionEvent.ACTION_MOVE, 386f, 174f)
        touch(MotionEvent.ACTION_CANCEL, 386f, 174f)
        assertEquals(AudioSettings.MIN_GAIN_DB, view.gainsDb[9])
        changes.clear()
        touch(MotionEvent.ACTION_MOVE, 386f, 14f)
        assertTrue(changes.isEmpty())
    }

    @Test
    fun aDisabledCurveIgnoresTouchAndTalkBack() {
        view.isEnabled = false
        touch(MotionEvent.ACTION_DOWN, firstBandX, 94f)
        hold(200)
        touch(MotionEvent.ACTION_MOVE, firstBandX, 14f)
        touch(MotionEvent.ACTION_UP, firstBandX, 14f)
        assertTrue(changes.isEmpty())
        val provider = view.accessibilityNodeProvider!!
        assertFalse(provider.performAction(0, AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD, null))
    }

    @Test
    fun talkBackStepsEachBandAndReadsIt() {
        val provider = view.accessibilityNodeProvider!!
        assertTrue(provider.performAction(3, AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD, null))
        val up = view.gainsDb[3]
        assertTrue(up > 0f)
        assertTrue(provider.performAction(3, AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD, null))
        assertTrue(provider.performAction(3, AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD, null))
        assertEquals(-up, view.gainsDb[3])
        assertFalse(provider.performAction(3, AccessibilityNodeInfoCompat.ACTION_CLICK, null))
        val node = provider.createAccessibilityNodeInfo(3)!!
        assertNotNull(node.contentDescription)
        assertEquals(android.widget.SeekBar::class.java.name, node.className.toString())
        assertEquals(-up, node.rangeInfo!!.current)
        assertTrue(node.actionList.any { it.id == AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD })
        // Never past the range.
        repeat(40) { provider.performAction(0, AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD, null) }
        assertEquals(AudioSettings.MAX_GAIN_DB, view.gainsDb[0])
    }

    @Test
    fun gainsAreTenBandsAndTheDrawingFollowsThem() {
        view.gainsDb = listOf(3f)
        assertEquals(10, view.gainsDb.size)
        assertEquals(listOf(3f) + List(9) { 0f }, view.gainsDb)
        val flat = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        view.gainsDb = List(10) { 0f }
        view.draw(Canvas(flat))
        val raised = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        view.gainsDb = List(10) { AudioSettings.MAX_GAIN_DB }
        view.draw(Canvas(raised))
        assertFalse(flat.sameAs(raised))
        // While a handle is held its value shows in a bubble: the drawing changes again.
        touch(MotionEvent.ACTION_DOWN, firstBandX, 14f)
        hold(200)
        val held = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(held))
        assertFalse(raised.sameAs(held))
        touch(MotionEvent.ACTION_UP, firstBandX, 14f)
    }
}
