/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import com.google.android.material.color.MaterialColors
import me.zhanghai.android.files.util.getColorByAttr

class HistogramView @JvmOverloads constructor(
    context: Context, attributes: AttributeSet? = null
) : View(context, attributes) {
    var histogram: Histogram? = null
        set(value) { field = value; invalidate() }

    private val radius = 8f * resources.displayMetrics.density
    private val bounds = RectF()
    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MaterialColors.getColor(
            this@HistogramView, com.google.android.material.R.attr.colorSurfaceContainerHighest,
            context.getColorByAttr(android.R.attr.colorBackground)
        )
    }
    private val luminancePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = MaterialColors.getColor(
            this@HistogramView, com.google.android.material.R.attr.colorOnSurfaceVariant,
            context.getColorByAttr(android.R.attr.textColorSecondary)
        )
        alpha = (255 * .4f).toInt()
    }
    private val channelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density
    }
    private val warningPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    init {
        isClickable = true
        isFocusable = true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        bounds.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(bounds, radius, radius, backgroundPaint)
        val value = histogram ?: return
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(bounds, radius, radius, Path.Direction.CW) })
        drawArea(canvas, smooth(value.luminance), luminancePaint)
        drawLine(canvas, smooth(value.red), Color.rgb(190, 92, 92))
        drawLine(canvas, smooth(value.green), Color.rgb(92, 166, 112))
        drawLine(canvas, smooth(value.blue), Color.rgb(92, 126, 190))
        canvas.restore()
        val side = 8f * resources.displayMetrics.density
        if (value.clippedShadows >= CLIPPING_WARNING_FRACTION) {
            warningPaint.color = Color.rgb(66, 118, 210)
            canvas.drawPath(Path().apply {
                moveTo(0f, height / 2f); lineTo(side, height / 2f - side); lineTo(side, height / 2f + side); close()
            }, warningPaint)
        }
        if (value.clippedHighlights >= CLIPPING_WARNING_FRACTION) {
            warningPaint.color = MaterialColors.getColor(
                this, androidx.appcompat.R.attr.colorError, Color.rgb(190, 70, 55)
            )
            canvas.drawPath(Path().apply {
                moveTo(width.toFloat(), height / 2f); lineTo(width - side, height / 2f - side)
                lineTo(width - side, height / 2f + side); close()
            }, warningPaint)
        }
    }

    private fun drawArea(canvas: Canvas, bins: FloatArray, paint: Paint) {
        val maximum = bins.maxOrNull()?.coerceAtLeast(1f) ?: return
        val path = Path().apply { moveTo(0f, height.toFloat()) }
        bins.forEachIndexed { index, count ->
            path.lineTo(index / 255f * width, height - count / maximum * height)
        }
        path.lineTo(width.toFloat(), height.toFloat())
        path.close()
        canvas.drawPath(path, paint)
    }

    private fun drawLine(canvas: Canvas, bins: FloatArray, color: Int) {
        val maximum = bins.maxOrNull()?.coerceAtLeast(1f) ?: return
        channelPaint.color = color
        channelPaint.alpha = 190
        val path = Path()
        bins.forEachIndexed { index, count ->
            val x = index / 255f * width
            val y = height - count / maximum * height
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, channelPaint)
    }

    private fun smooth(bins: IntArray) = FloatArray(256) { index ->
        var sum = 0
        var count = 0
        for (neighbour in index - 2..index + 2) if (neighbour in bins.indices) {
            sum += bins[neighbour]
            ++count
        }
        sum.toFloat() / count
    }
}

const val CLIPPING_WARNING_FRACTION = .005f
