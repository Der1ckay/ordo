/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class CrossfadeSubtitleToolbarTest {
    @Test
    fun subtitleChangesBeforeAndAfterTheToolbarCreatesItsTextView() {
        val activityController = Robolectric.buildActivity(AppCompatActivity::class.java)
        activityController.get().setTheme(R.style.Theme_MaterialFiles)
        val activity = activityController.setup().get()
        val toolbar = CrossfadeSubtitleToolbar(activity)

        toolbar.subtitle = "Initial"
        assertEquals("Initial", toolbar.subtitle)
        toolbar.subtitle = "Updated"
        assertEquals("Updated", toolbar.subtitle)
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
        assertEquals("Updated", toolbar.subtitle)
    }

    @Test
    fun settingSubtitleToNullClearsIt() {
        val activityController = Robolectric.buildActivity(AppCompatActivity::class.java)
        activityController.get().setTheme(R.style.Theme_MaterialFiles)
        val toolbar = CrossfadeSubtitleToolbar(activityController.setup().get())
        toolbar.subtitle = "Existing"

        toolbar.subtitle = null
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)

        assertEquals(null, toolbar.subtitle)
    }
}
