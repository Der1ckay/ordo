/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class AnimatedListAdapterTest {
    private class TestAnimatedAdapter(
        override val isAnimationEnabled: Boolean = true
    ) : AnimatedListAdapter<String, RecyclerView.ViewHolder>(
        object : DiffUtil.ItemCallback<String>() {
            override fun areItemsTheSame(oldItem: String, newItem: String): Boolean = oldItem == newItem

            override fun areContentsTheSame(oldItem: String, newItem: String): Boolean = oldItem == newItem
        }
    ) {
        fun bindAnimation(holder: RecyclerView.ViewHolder) = bindViewHolderAnimation(holder)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
            object : RecyclerView.ViewHolder(View(parent.context)) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            bindViewHolderAnimation(holder)
        }
    }

    private fun recycler(): RecyclerView {
        val context = RuntimeEnvironment.getApplication()
        return RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            layoutParams = FrameLayout.LayoutParams(200, 400)
            measure(
                View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)
            )
            layout(0, 0, 200, 400)
        }
    }

    @Test
    fun replaceWithClearStartsStaggeredItemAnimationUntilMainLooperStopsIt() {
        val adapter = TestAnimatedAdapter()
        val recycler = recycler()
        adapter.onAttachedToRecyclerView(recycler)
        adapter.replace(listOf("a", "b"), clear = true)

        val holder = adapter.onCreateViewHolder(recycler, 0)
        recycler.addView(holder.itemView)
        adapter.bindAnimation(holder)
        assertNotNull(holder.itemView.animation)

        shadowOf(Looper.getMainLooper()).idle()
        val next = adapter.onCreateViewHolder(recycler, 0)
        adapter.bindAnimation(next)
        assertNull(next.itemView.animation)

        adapter.onDetachedFromRecyclerView(recycler)
    }

    @Test
    fun disabledAnimationNeverStartsOnBind() {
        val adapter = TestAnimatedAdapter(isAnimationEnabled = false)
        val recycler = recycler()
        adapter.onAttachedToRecyclerView(recycler)
        adapter.replace(listOf("a"), clear = true)
        val holder = adapter.onCreateViewHolder(recycler, 0)
        adapter.bindAnimation(holder)
        assertNull(holder.itemView.animation)
        adapter.onDetachedFromRecyclerView(recycler)
    }

    @Test
    fun scrollClearsRunningItemAnimation() {
        val adapter = TestAnimatedAdapter()
        val recycler = recycler()
        adapter.onAttachedToRecyclerView(recycler)
        adapter.replace(listOf("a"), clear = true)

        val holder = adapter.onCreateViewHolder(recycler, 0)
        recycler.addView(holder.itemView)
        adapter.bindAnimation(holder)
        assertNotNull(holder.itemView.animation)

        val listenerField =
            AnimatedListAdapter::class.java.getDeclaredField("clearAnimationListener").apply {
                isAccessible = true
            }
        val listener = listenerField.get(adapter) as RecyclerView.OnScrollListener
        listener.onScrollStateChanged(recycler, RecyclerView.SCROLL_STATE_DRAGGING)
        assertNull(holder.itemView.animation)
        adapter.onDetachedFromRecyclerView(recycler)
    }

    @Test
    fun clearAndRefreshResetAnimationGateForNextBind() {
        val adapter = TestAnimatedAdapter()
        val recycler = recycler()
        adapter.onAttachedToRecyclerView(recycler)
        adapter.replace(listOf("a", "b"), clear = true)
        shadowOf(Looper.getMainLooper()).idle()

        adapter.clear()
        adapter.replace(listOf("c"), clear = false)
        val afterClear = adapter.onCreateViewHolder(recycler, 0)
        adapter.bindAnimation(afterClear)
        // clear() resets and enables animation again; without clear on replace, animation stays as left by clear.
        assertNotNull(afterClear.itemView.animation)
        shadowOf(Looper.getMainLooper()).idle()

        adapter.refresh()
        val afterRefresh = adapter.onCreateViewHolder(recycler, 0)
        recycler.addView(afterRefresh.itemView)
        adapter.bindAnimation(afterRefresh)
        assertNotNull(afterRefresh.itemView.animation)
        assertTrue(adapter.itemCount == 1)
        adapter.onDetachedFromRecyclerView(recycler)
    }
}
