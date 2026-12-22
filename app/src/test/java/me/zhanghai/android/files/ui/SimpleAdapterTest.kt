/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SimpleAdapterTest {
    private data class Item(val id: Long, val name: String)

    private class TestSimpleAdapter(
        override val hasStableIds: Boolean
    ) : SimpleAdapter<Item, RecyclerView.ViewHolder>() {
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

                    override fun onItemRangeChanged(positionStart: Int, itemCount: Int) {
                        events += "chg:$positionStart:$itemCount"
                    }

                    override fun onChanged() {
                        events += "changed"
                    }
                }
            )
        }

        override fun getItemId(position: Int): Long =
            if (hasStableIds) getItem(position).id else super.getItemId(position)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
            object : RecyclerView.ViewHolder(View(parent.context)) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
    }

    @Test
    fun mutationsNotifyAndExposeListState() {
        val adapter = TestSimpleAdapter(hasStableIds = true)
        val context = RuntimeEnvironment.getApplication()

        adapter.addAll(listOf(Item(1, "a"), Item(2, "b")))
        assertEquals(listOf("ins:0:2"), adapter.events)
        assertEquals(2, adapter.itemCount)
        assertEquals("a", adapter.getItem(0).name)

        adapter.events.clear()
        adapter.add(Item(3, "c"))
        assertEquals(listOf("ins:2:1"), adapter.events)

        adapter.events.clear()
        adapter.add(1, Item(9, "insert"))
        assertEquals(listOf("ins:1:1"), adapter.events)
        assertEquals(9L, adapter.getItemId(1))

        adapter.events.clear()
        adapter[2] = Item(2, "B")
        assertEquals(listOf("chg:2:1"), adapter.events)
        assertEquals("B", adapter.getItem(2).name)

        adapter.events.clear()
        assertEquals(Item(9, "insert"), adapter.remove(1))
        assertEquals(listOf("rem:1:1"), adapter.events)

        adapter.events.clear()
        adapter.replace(listOf(Item(10, "x"), Item(11, "y")))
        assertEquals(listOf("changed"), adapter.events)
        assertEquals(2, adapter.list.size)

        adapter.events.clear()
        adapter.clear()
        assertEquals(listOf("rem:0:2"), adapter.events)
        assertTrue(adapter.list.isEmpty())

        assertEquals(0, adapter.itemCount)
        assertEquals(context.packageName, RuntimeEnvironment.getApplication().packageName)
    }

    @Test
    fun stableIdLookupsChangeAndRemoveById() {
        val adapter = TestSimpleAdapter(hasStableIds = true)
        adapter.addAll(listOf(Item(5, "five"), Item(7, "seven"), Item(9, "nine")))

        assertEquals(1, adapter.findPositionById(7))
        assertEquals(RecyclerView.NO_POSITION, adapter.findPositionById(100))

        adapter.events.clear()
        adapter.notifyItemChangedById(7)
        assertEquals(listOf("chg:1:1"), adapter.events)

        adapter.events.clear()
        adapter.notifyItemChangedById(100)
        assertTrue(adapter.events.isEmpty())

        assertEquals(Item(5, "five"), adapter.removeById(5))
        assertEquals(2, adapter.itemCount)
        assertNull(adapter.removeById(5))
    }

    @Test
    fun withoutStableIdsFindByIdMissesDefaultIds() {
        val adapter = TestSimpleAdapter(hasStableIds = false)
        adapter.add(Item(1, "a"))
        assertEquals(RecyclerView.NO_POSITION, adapter.findPositionById(1))
        assertNull(adapter.removeById(1))
        assertEquals(1, adapter.itemCount)
    }
}
