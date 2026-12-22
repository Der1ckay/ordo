/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

data class ClippingOverlay(val width: Int, val height: Int, val pixels: IntArray)

class ClippingOverlayView @JvmOverloads constructor(
    context: Context, attributes: AttributeSet? = null
) : View(context, attributes) {
    var imageBounds = RectF()
        set(value) { field = value; invalidate() }
    var overlay: ClippingOverlay? = null
        set(value) {
            if (field === value) return
            field = value
            bitmap?.recycle()
            bitmap = value?.let {
                Bitmap.createBitmap(it.pixels, it.width, it.height, Bitmap.Config.ARGB_8888)
            }
            invalidate()
        }
    private var bitmap: Bitmap? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        bitmap?.let { canvas.drawBitmap(it, null, imageBounds, paint) }
    }

    override fun onDetachedFromWindow() {
        bitmap?.recycle()
        bitmap = null
        super.onDetachedFromWindow()
    }
}
