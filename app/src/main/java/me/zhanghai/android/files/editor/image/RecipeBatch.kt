/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import java.util.concurrent.CancellationException

fun interface RecipeBatchStore<T> {
    /** Returns false for a target that is not a supported image. */
    fun apply(target: T): Boolean
}

data class RecipeBatchFailure<T>(val target: T, val message: String)

data class RecipeBatchResult<T>(
    val done: Int,
    val skipped: Int,
    val failed: List<RecipeBatchFailure<T>>
)

fun <T> applyRecipeBatch(
    targets: List<T>,
    store: RecipeBatchStore<T>,
    isCancelled: () -> Boolean = { false },
    onProgress: (processed: Int, total: Int) -> Unit = { _, _ -> }
): RecipeBatchResult<T> {
    var done = 0
    var skipped = 0
    val failures = ArrayList<RecipeBatchFailure<T>>()
    targets.forEachIndexed { index, target ->
        if (isCancelled()) throw CancellationException()
        try {
            if (store.apply(target)) done++ else skipped++
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failures += RecipeBatchFailure(target, e.message ?: e.javaClass.simpleName)
        } catch (e: OutOfMemoryError) {
            // A huge picture fails on its own; the other pictures still get the settings.
            failures += RecipeBatchFailure(target, e.message ?: e.javaClass.simpleName)
        }
        onProgress(index + 1, targets.size)
    }
    return RecipeBatchResult(done, skipped, failures)
}
