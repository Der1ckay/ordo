/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.animation.ValueAnimator
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.valueCompat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

@RunWith(RobolectricTestRunner::class)
class MotionTest {
    private lateinit var controller: ActivityController<AppCompatActivity>
    private var previousMotion: String = "full"
    private var previousDurationScale: Float = 1f

    @Before
    fun setUp() {
        useRobolectricApplication()
        previousMotion = Settings.MOTION.valueCompat
        previousDurationScale = ValueAnimator.getDurationScale()
        setDurationScale(1f)
        controller = Robolectric.buildActivity(AppCompatActivity::class.java).setup()
    }

    @After
    fun tearDown() {
        Settings.MOTION.putValue(previousMotion)
        setDurationScale(previousDurationScale)
        if (::controller.isInitialized) {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun motionFlagsFollowSettingAndAnimatorDurationScale() {
        Settings.MOTION.putValue("full")
        assertTrue(Motion.any)
        assertTrue(Motion.full)

        Settings.MOTION.putValue("subtle")
        assertTrue(Motion.any)
        assertFalse(Motion.full)

        Settings.MOTION.putValue("off")
        assertFalse(Motion.any)
        assertFalse(Motion.full)

        Settings.MOTION.putValue("full")
        setDurationScale(0f)
        assertFalse("animator duration scale 0 disables motion", Motion.any)
        assertFalse(Motion.full)
    }

    @Test
    fun onFirstSightRunsOnceWhenViewBecomesVisibleAndReplacementCancelsPending() {
        val activity = controller.get()
        val root = FrameLayout(activity)
        val view = View(activity)
        root.addView(view, FrameLayout.LayoutParams(120, 0))
        activity.setContentView(root)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, view.height)

        var first = 0
        var second = 0
        view.onFirstSight { first++ }
        view.onFirstSight { second++ }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, first)
        assertEquals(0, second)

        view.layoutParams = FrameLayout.LayoutParams(120, 80)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 200, 200)
        view.viewTreeObserver.dispatchOnGlobalLayout()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(0, first)
        assertEquals(1, second)

        view.onFirstSight { first++ }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, first)
        assertEquals(1, second)
    }

    @Test
    fun onFirstSightDoesNotRunWhileHeightIsZero() {
        val activity = controller.get()
        val view = View(activity)
        activity.setContentView(view, FrameLayout.LayoutParams(100, 0))
        shadowOf(Looper.getMainLooper()).idle()

        var seen = 0
        view.onFirstSight { seen++ }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, seen)
        assertEquals(0, view.height)
    }

    // ValueAnimator.setDurationScale is @hide; Robolectric has no hidden-API checks.
    private fun setDurationScale(scale: Float) {
        ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType)
            .invoke(null, scale)
    }
}
