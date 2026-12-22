/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package me.zhanghai.android.files.vault

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.recyclerview.widget.RecyclerView

/**
 * Measures the complete grid when hosted inside the Vault's outer ScrollView.
 * The outer pane owns vertical scrolling; this view only lays out its full content.
 */
class VaultWrapContentRecyclerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : RecyclerView(context, attrs, defStyleAttr) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val unconstrainedHeight = MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        super.onMeasure(widthMeasureSpec, unconstrainedHeight)
    }
}
