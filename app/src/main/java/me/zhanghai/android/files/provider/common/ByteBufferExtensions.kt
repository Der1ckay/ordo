/*
 * Copyright (c) 2024 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.provider.common

import java.nio.ByteBuffer
import kotlin.reflect.KClass

private val EMPTY_BYTE_BUFFER = ByteBuffer.allocate(0)

val KClass<ByteBuffer>.EMPTY: ByteBuffer
    get() = EMPTY_BYTE_BUFFER

/**
 * Consume all remaining bytes as a heap array, copying only if the buffer isn't array-backed (e.g.
 * a direct buffer from libarchive). Returns the array and the offset of the first byte; the length
 * is the remaining count before the call.
 */
fun ByteBuffer.consumeToArray(): Pair<ByteArray, Int> =
    if (hasArray() && !isReadOnly) {
        val offset = arrayOffset() + position()
        array() to offset.also { position(limit()) }
    } else {
        ByteArray(remaining()).also { get(it) } to 0
    }
