/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.util

import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Wait for both the context's file lookup and the XML load off the caller's thread. */
internal suspend fun loadPreferences(open: () -> SharedPreferences): SharedPreferences = withContext(Dispatchers.IO) {
    open().also { it.all }
}
