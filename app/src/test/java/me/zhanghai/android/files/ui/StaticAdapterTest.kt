/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class StaticAdapterTest {
    @Test
    fun itemCountChangesNotifyInsertAndRemoveAndSameValueIsNoOp() {
        val adapter = StaticAdapter(android.R.layout.simple_list_item_1)
        val events = mutableListOf<String>()
        adapter.registerAdapterDataObserver(
            object : RecyclerView.AdapterDataObserver() {
                override fun onItemRangeInserted(positionStart: Int, itemCount: Int) {
                    events += "ins:$positionStart:$itemCount"
                }

                override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) {
                    events += "rem:$positionStart:$itemCount"
                }
            }
        )

        assertEquals(1, adapter.itemCount)
        assertEquals(0L, adapter.getItemId(0))

        adapter.itemCount = 1
        assertTrue(events.isEmpty())

        adapter.itemCount = 4
        assertEquals(listOf("ins:1:3"), events)
        assertEquals(4, adapter.itemCount)
        assertEquals(3L, adapter.getItemId(3))

        events.clear()
        adapter.itemCount = 2
        assertEquals(listOf("rem:2:2"), events)
        assertEquals(2, adapter.itemCount)
    }

    @Test
    fun bindWiresClickListenerWithBoundPosition() {
        val clicks = mutableListOf<Int>()
        val adapter = StaticAdapter(R.layout.dropdown_item, listener = { clicks += it })
        val parent = FrameLayout(
            android.view.ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MaterialFiles)
        )
        val holder = adapter.onCreateViewHolder(parent, 0)
        adapter.itemCount = 3
        adapter.onBindViewHolder(holder, 2)

        holder.itemView.performClick()
        assertEquals(listOf(2), clicks)
    }

    @Test
    fun bindWithoutListenerDoesNotRequireClickHandler() {
        val adapter = StaticAdapter(android.R.layout.simple_list_item_1)
        val parent = FrameLayout(RuntimeEnvironment.getApplication())
        val holder = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(holder, 0)
        assertTrue(holder.itemView.hasOnClickListeners().not())
    }
}
