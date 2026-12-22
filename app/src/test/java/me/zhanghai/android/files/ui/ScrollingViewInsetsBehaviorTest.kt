/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.graphics.Insets
import android.view.View
import android.view.WindowInsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class ScrollingViewInsetsBehaviorTest {
    @Test
    fun listenerAddsHorizontalBarsAndLargerKeyboardInsetToOriginalPadding() {
        val view = View(RuntimeEnvironment.getApplication()).apply { setPadding(3, 5, 7, 11) }
        val listener = ScrollingViewOnApplyWindowInsetsListener(view, applyHorizontalInsets = true)
        val insets = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.statusBars(), Insets.of(13, 17, 19, 0))
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 23))
            .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, 41))
            .build()

        assertSame(insets, listener.onApplyWindowInsets(view, insets))

        assertEquals(16, view.paddingLeft)
        assertEquals(5, view.paddingTop)
        assertEquals(26, view.paddingRight)
        assertEquals(52, view.paddingBottom)
    }

    @Test
    fun repeatedInsetsAreBasedOnInitialPaddingInsteadOfAccumulating() {
        val view = View(RuntimeEnvironment.getApplication()).apply { setPadding(2, 4, 6, 8) }
        val listener = ScrollingViewOnApplyWindowInsetsListener(view)
        val first = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 30))
            .build()
        val second = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 10))
            .build()

        listener.onApplyWindowInsets(view, first)
        listener.onApplyWindowInsets(view, second)

        assertEquals(2, view.paddingLeft)
        assertEquals(6, view.paddingRight)
        assertEquals(18, view.paddingBottom)
    }
}
