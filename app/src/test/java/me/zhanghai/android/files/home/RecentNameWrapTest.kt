/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

import android.net.Uri
import android.view.ContextThemeWrapper
import android.widget.FrameLayout
import android.widget.TextView
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.ui.WordBreaks
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Farm 1.1.1, landscape: a recent file's name on two lines broke inside its extension ("…_01_092.hp|rof"), because
 * the home tile set the plain name, which has no place to wrap. It gets the breakable name the file grid uses.
 */
@RunWith(RobolectricTestRunner::class)
class RecentNameWrapTest {
    @Test
    fun twoLineRecentNameCanWrapAfterItsSeparators() {
        useRobolectricApplication()
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MaterialFiles)
        val adapter = RecentFileAdapter({}, { _, _ -> })
        val name = "2026-12-15_02-57-01_092.hprof"
        adapter.items = listOf(
            RecentFile(
                Paths.get("/storage/emulated/0/Download/$name"), Uri.parse("file:///storage/emulated/0/Download/$name"),
                name, "application/octet-stream", null
            )
        )
        adapter.nameLines = 2
        val holder = adapter.onCreateViewHolder(FrameLayout(context), 0)
        adapter.onBindViewHolder(holder, 0)

        val nameText = holder.itemView.findViewById<TextView>(R.id.nameText)
        assertEquals(WordBreaks.breakableName(name), nameText.text.toString())
        assertEquals(2, nameText.maxLines)
    }
}
