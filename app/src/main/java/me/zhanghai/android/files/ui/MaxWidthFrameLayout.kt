/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.content.Context
import android.util.AttributeSet
import android.view.View.MeasureSpec
import android.widget.FrameLayout

internal fun cappedWidth(width: Int, maximum: Int): Int =
    if (maximum > 0) width.coerceAtMost(maximum) else width

/** Keeps long rows readable without changing their phone-width behavior. */
class MaxWidthFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {
    private val maximumWidth = context.obtainStyledAttributes(attrs, intArrayOf(android.R.attr.maxWidth)).let {
        try {
            it.getDimensionPixelSize(0, 0)
        } finally {
            it.recycle()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val measuredWidth = cappedWidth(width, maximumWidth)
        val cappedSpec = if (measuredWidth == width) widthMeasureSpec else {
            MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.getMode(widthMeasureSpec))
        }
        super.onMeasure(cappedSpec, heightMeasureSpec)
    }
}
