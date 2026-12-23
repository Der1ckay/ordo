/*
 * Copyright (c) 2020 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import androidx.annotation.Dimension

/**
 * Selection is indicated by the check badge on each file item. Keep the item surface neutral so
 * selecting files does not add a second, competing outline around the entire tile or row.
 */
object CheckableItemBackground {
    fun create(
        @Dimension(unit = Dimension.DP) insetDp: Float,
        @Dimension(unit = Dimension.DP) cornerSizeDp: Float,
        context: Context
    ): Drawable = ColorDrawable(Color.TRANSPARENT)
}
