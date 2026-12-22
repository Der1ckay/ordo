/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.file

import androidx.annotation.ColorInt
import androidx.annotation.StringRes
import me.zhanghai.android.files.R

/** Stable preference values; null keeps the original drawable or stateful tint exactly as it was. */
enum class FolderColor(
    val value: String,
    @StringRes val labelRes: Int,
    @ColorInt private val light: Int? = null,
    @ColorInt private val dark: Int? = null
) {
    THEME("theme", R.string.folder_color_theme),
    YELLOW("yellow", R.string.folder_color_yellow, 0xFF795800.toInt(), 0xFFF6CE55.toInt()),
    ORANGE("orange", R.string.folder_color_orange, 0xFFA34100.toInt(), 0xFFFFB77C.toInt()),
    RED("red", R.string.folder_color_red, 0xFFB3261E.toInt(), 0xFFFFB4AB.toInt()),
    PINK("pink", R.string.folder_color_pink, 0xFFA52664.toInt(), 0xFFFFAFD2.toInt()),
    PURPLE("purple", R.string.folder_color_purple, 0xFF7439A6.toInt(), 0xFFDDB8FF.toInt()),
    BLUE("blue", R.string.folder_color_blue, 0xFF225BB5.toInt(), 0xFFA9C7FF.toInt()),
    TEAL("teal", R.string.folder_color_teal, 0xFF006B63.toInt(), 0xFF78D8CB.toInt()),
    GREEN("green", R.string.folder_color_green, 0xFF326B2D.toInt(), 0xFFA3D993.toInt());

    @ColorInt
    fun tint(night: Boolean): Int? = if (night) dark else light

    companion object {
        fun resolve(own: String?, default: String): FolderColor =
            own?.let(::fromValue)?.takeUnless { it == THEME } ?: fromValue(default)

        fun fromValue(value: String): FolderColor = entries.find { it.value == value } ?: THEME
    }
}

/** Null means keep the caller's existing (possibly stateful) tint or drawable colours. */
fun folderIconColor(own: String?, default: String, night: Boolean): Int? =
    FolderColor.resolve(own, default).tint(night)
