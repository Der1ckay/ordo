/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.view.View
import android.view.ViewGroup
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class MasonryLayoutBehaviorTest {
    @Test
    fun measuresAndStacksVisibleCardsInIndependentColumns() {
        val layout = MasonryLayout(RuntimeEnvironment.getApplication()).apply {
            setPadding(10, 5, 10, 7)
            columnCount = 2
        }
        val first = addCard(layout, 100, left = 2, top = 3, right = 4, bottom = 5)
        val second = addCard(layout, 60)
        val gone = addCard(layout, 500).apply { visibility = View.GONE }
        val third = addCard(layout, 30)

        layout.measure(exactly(220), atMost(1000))
        layout.layout(0, 0, 220, layout.measuredHeight)

        assertEquals(94, first.measuredWidth)
        assertEquals(12, first.left)
        assertEquals(8, first.top)
        assertEquals(110, second.left)
        assertEquals(5, second.top)
        assertEquals(10, third.left)
        assertEquals(113, third.top)
        assertEquals(150, layout.measuredHeight)
        assertEquals(0, gone.measuredHeight)
    }

    @Test
    fun rtlMirrorsColumnsWithoutChangingCardOrderOrVerticalStacking() {
        val layout = MasonryLayout(RuntimeEnvironment.getApplication()).apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            columnCount = 2
        }
        val first = addCard(layout, 40)
        val second = addCard(layout, 50)
        val third = addCard(layout, 20)

        layout.measure(exactly(200), atMost(500))
        layout.layout(0, 0, 200, layout.measuredHeight)

        assertEquals(100, first.left)
        assertEquals(0, second.left)
        assertEquals(100, third.left)
        assertEquals(40, third.top)
    }

    @Test
    fun zeroColumnsIsCoercedToOneAndEmptyLayoutOnlyUsesPadding() {
        val layout = MasonryLayout(RuntimeEnvironment.getApplication()).apply {
            columnCount = 0
            setPadding(4, 6, 8, 10)
        }

        layout.measure(exactly(300), atMost(500))

        assertEquals(1, layout.columnCount)
        assertEquals(16, layout.measuredHeight)
    }

    private fun addCard(
        parent: MasonryLayout,
        height: Int,
        left: Int = 0,
        top: Int = 0,
        right: Int = 0,
        bottom: Int = 0
    ): View = View(parent.context).also {
        val params = ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height).apply {
            setMargins(left, top, right, bottom)
        }
        parent.addView(it, params)
    }

    private fun exactly(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
    private fun atMost(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.AT_MOST)
}
