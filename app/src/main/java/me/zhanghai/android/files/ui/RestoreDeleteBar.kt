/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import com.google.android.material.button.MaterialButton
import android.view.animation.DecelerateInterpolator
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.R

/**
 * A bottom bar reaches the screen edge; only its content stays clear of the system bars and the
 * keyboard.
 */
fun View.fitBottomBarInsets() {
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, windowInsets ->
        val insets = windowInsets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
                WindowInsetsCompat.Type.ime()
        )
        view.updatePadding(left = insets.left, right = insets.right, bottom = insets.bottom)
        windowInsets
    }
}

/** Wires the bar from `restore_delete_bar_include.xml`. */
fun View.setUpRestoreDeleteBar(
    onRestore: () -> Unit,
    onDelete: () -> Unit,
    onMove: (() -> Unit)? = null
) {
    fitBottomBarInsets()
    findViewById<View>(R.id.moveButton).apply {
        isVisible = onMove != null
        setOnClickListener { onMove?.invoke() }
    }
    findViewById<View>(R.id.restoreButton).setOnClickListener { onRestore() }

    val deleteButton = findViewById<MaterialButton>(R.id.deletePermanentlyButton)
    val progress = findViewById<View>(R.id.deleteHoldProgress)
    val density = resources.displayMetrics.density
    progress.background = GradientDrawable().apply {
        setColor(0x66D32F2F)
        cornerRadius = 8 * density
    }
    progress.pivotX = 0f
    progress.scaleX = 0f
    progress.isVisible = false

    var holdAnimator: ValueAnimator? = null
    var confirmed = false
    deleteButton.setOnTouchListener { _, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                holdAnimator?.cancel()
                confirmed = false
                progress.scaleX = 0f
                progress.isVisible = true
                deleteButton.isPressed = true
                holdAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 850L
                    addUpdateListener { animator ->
                        progress.scaleX = animator.animatedValue as Float
                    }
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            if (!confirmed && progress.scaleX >= 0.999f) {
                                confirmed = true
                                progress.isVisible = false
                                deleteButton.isPressed = false
                                onDelete()
                            }
                        }
                    })
                    start()
                }
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                holdAnimator?.cancel()
                holdAnimator = null
                progress.animate().cancel()
                progress.isVisible = false
                progress.scaleX = 0f
                deleteButton.isPressed = false
                true
            }
            else -> true
        }
    }
}

fun View.showRestoreDeleteBar(show: Boolean, list: RecyclerView) {
    if (show && !isVisible) {
        // Slides up from the bottom edge instead of popping in.
        translationY = resources.displayMetrics.density * 72
        animate().translationY(0f).setDuration(220).setInterpolator(DecelerateInterpolator())
            .start()
    }
    isVisible = show
    // Keeps the last rows reachable above the bar. The list's own bottom padding is set to the navigation bar's
    // height by CoordinatorScrollingFrameLayout on every measure, so the bar's height goes to the list's parent;
    // the bar's own padding is that same navigation bar height, which the list already keeps free.
    val listParent = list.parent as View
    if (show) {
        doOnLayout { listParent.updatePadding(bottom = height - paddingBottom) }
    } else {
        listParent.updatePadding(bottom = 0)
    }
}
