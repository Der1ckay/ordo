/*
 * Copyright (c) 2024 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.storage

/** Parses a TCP port; null if empty text is given without a default, not a number, or outside 1..65535. */
internal fun parsePort(text: String?, default: Int): Int? =
    if (text == null) default else text.toIntOrNull()?.takeIf { it in 1..65535 }
