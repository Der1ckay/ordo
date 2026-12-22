/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ListAdapterTest {
    private data class Row(val id: Int, val label: String)

    private class TestListAdapter : ListAdapter<Row, RecyclerView.ViewHolder>(
        object : DiffUtil.ItemCallback<Row>() {
            override fun areItemsTheSame(oldItem: Row, newItem: Row): Boolean = oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: Row, newItem: Row): Boolean = oldItem == newItem
        }
    ) {
        val events = mutableListOf<String>()

        init {
            registerAdapterDataObserver(
                object : RecyclerView.AdapterDataObserver() {
                    override fun onItemRangeInserted(positionStart: Int, itemCount: Int) {
                        events += "ins:$positionStart:$itemCount"
                    }

                    override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) {
                        events += "rem:$positionStart:$itemCount"
                    }

                    override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) {
                        events += "chg:$positionStart:$itemCount"
                    }

                    override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) {
                        events += "mov:$fromPosition:$toPosition"
                    }

                    override fun onChanged() {
                        events += "changed"
                    }
                }
            )
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
            object : RecyclerView.ViewHolder(View(parent.context)) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
    }

    @Test
    fun replaceClearAndRefreshDriveNotificationsAndItemAccess() {
        val adapter = TestListAdapter()

        adapter.replace(listOf(Row(1, "a"), Row(2, "b")), clear = false)
        assertEquals(2, adapter.itemCount)
        assertEquals(Row(1, "a"), adapter.getItem(0))
        assertEquals(RecyclerView.NO_ID, adapter.getItemId(0))
        assertTrue(adapter.events.any { it.startsWith("ins:") })

        adapter.events.clear()
        adapter.replace(listOf(Row(1, "A"), Row(3, "c")), clear = true)
        assertTrue(adapter.events.any { it.startsWith("rem:") })
        assertTrue(adapter.events.any { it.startsWith("ins:") })
        assertEquals(listOf(Row(1, "A"), Row(3, "c")), adapter.list)

        adapter.events.clear()
        adapter.refresh()
        assertTrue(adapter.events.any { it.startsWith("rem:") })
        assertTrue(adapter.events.any { it.startsWith("ins:") })
        assertEquals(2, adapter.itemCount)

        adapter.replace(listOf(Row(5, "z")), clear = false)
        val parent = object : ViewGroup(RuntimeEnvironment.getApplication()) {
            override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = Unit
        }
        val holder = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(holder, 0)

        adapter.events.clear()
        adapter.clear()
        assertEquals(listOf("rem:0:1"), adapter.events)
        assertTrue(adapter.list.isEmpty())
    }
}
