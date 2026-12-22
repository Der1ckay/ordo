/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.graphics.Rect
import android.view.View
import android.view.WindowInsets
import androidx.core.view.WindowInsetsCompat
import me.zhanghai.android.fastscroll.FastScroller

class ScrollingViewOnApplyWindowInsetsListener(
    view: View,
    private val fastScroller: FastScroller? = null,
    private val applyHorizontalInsets: Boolean = false
) : View.OnApplyWindowInsetsListener {
    private val initialPadding =
        Rect(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)

    init {
        fastScroller?.setPadding(0, 0, 0, 0)
    }

    override fun onApplyWindowInsets(view: View, insets: WindowInsets): WindowInsets {
        val windowInsets = WindowInsetsCompat.toWindowInsetsCompat(insets, view)
        val horizontalInsets = if (applyHorizontalInsets) {
            windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
        } else {
            androidx.core.graphics.Insets.NONE
        }
        // The keyboard too, as systemWindowInsetBottom did: edge to edge, adjustResize no longer shrinks the window.
        val bottomInset =
            windowInsets.getInsets(WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.ime()).bottom
        view.setPadding(
            scrollingViewPadding(initialPadding.left, horizontalInsets.left), initialPadding.top,
            scrollingViewPadding(initialPadding.right, horizontalInsets.right),
            scrollingViewPadding(initialPadding.bottom, bottomInset)
        )
        fastScroller?.setPadding(0, 0, 0, bottomInset)
        return insets
    }
}

internal fun scrollingViewPadding(initialPadding: Int, systemInset: Int): Int = initialPadding + systemInset
