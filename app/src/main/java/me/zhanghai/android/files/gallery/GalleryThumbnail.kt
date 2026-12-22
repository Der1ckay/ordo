/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.gallery

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import com.google.android.material.R as MaterialR
import me.zhanghai.android.files.R
import me.zhanghai.android.files.util.getColorByAttr

/** Calm surface fill while a gallery thumbnail is still loading. */
internal fun galleryThumbnailLoadingDrawable(context: Context): Drawable =
    ColorDrawable(galleryThumbnailSurfaceColor(context))

/**
 * Failed gallery thumbnail: the same calm surface as loading, with a centred broken-image pictogram
 * tinted [MaterialR.attr.colorOnSurfaceVariant]. ShapeableImageView clips it to the rounded tile.
 */
internal fun galleryThumbnailErrorDrawable(context: Context): Drawable =
    GalleryThumbnailErrorDrawable(context)

internal fun galleryThumbnailUnavailableDescription(context: Context): String =
    context.getString(R.string.gallery_thumbnail_unavailable)

internal fun galleryThumbnailUnavailableContentDescription(
    context: Context,
    baseDescription: String
): String =
    listOf(baseDescription, galleryThumbnailUnavailableDescription(context)).joinToString(", ")

internal fun galleryThumbnailSurfaceColor(context: Context): Int =
    context.getColorByAttr(MaterialR.attr.colorSurfaceContainerHigh)

internal class GalleryThumbnailErrorDrawable(context: Context) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = galleryThumbnailSurfaceColor(context)
    }
    internal val glyph =
        ContextCompat.getDrawable(context, R.drawable.broken_image_icon_24dp)!!.mutate().apply {
            setTint(context.getColorByAttr(MaterialR.attr.colorOnSurfaceVariant))
        }

    override fun onBoundsChange(bounds: Rect) {
        val glyphSize =
            (minOf(bounds.width(), bounds.height()) * GLYPH_FRACTION).toInt().coerceAtLeast(1)
        val left = bounds.centerX() - glyphSize / 2
        val top = bounds.centerY() - glyphSize / 2
        glyph.setBounds(left, top, left + glyphSize, top + glyphSize)
    }

    override fun draw(canvas: Canvas) {
        canvas.drawRect(bounds, fill)
        glyph.draw(canvas)
    }

    override fun setAlpha(alpha: Int) {
        fill.alpha = alpha
        glyph.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fill.colorFilter = colorFilter
        glyph.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE

    companion object {
        private const val GLYPH_FRACTION = 0.28f
    }
}
