/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.content.resolver

import android.database.Cursor
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class CursorExtensionsTest {
    @Test
    fun moveToFirstRequiresAtLeastOneRow() {
        cursor(moveToFirst = true).moveToFirstOrThrow()
        val exception = assertThrows(ResolverException::class.java) {
            cursor(moveToFirst = false).moveToFirstOrThrow()
        }
        assertEquals("Cursor.moveToFirst() returned false", exception.message)
    }

    @Test
    fun optionalColumnsReturnTypedValuesOrNull() {
        val cursor = cursor(
            columns = linkedMapOf("integer" to 0, "long" to 1, "text" to 2, "null" to 3),
            values = listOf(12, 9_000_000_000L, "value", null)
        )

        assertEquals(0, cursor.getColumnIndexOrNull("integer"))
        assertNull(cursor.getColumnIndexOrNull("missing"))
        assertEquals(12, cursor.getInt("integer"))
        assertEquals(9_000_000_000L, cursor.getLong("long"))
        assertEquals("value", cursor.getString("text"))
        assertEquals(2, cursor.requireColumnIndex("text"))
        assertEquals("value", cursor.requireString("text"))
        assertNull(cursor.getString("null"))
        assertNull(cursor.getInt("missing"))
        assertNull(cursor.getLong("missing"))
        assertNull(cursor.getString("missing"))
    }

    @Test
    fun requiredColumnWrapsTheCursorFailure() {
        val cause = IllegalArgumentException("missing column")
        val cursor = cursor(columnFailure = cause)

        val exception = assertThrows(ResolverException::class.java) {
            cursor.requireColumnIndex("missing")
        }
        assertSame(cause, exception.cause)
    }

    @Test
    fun requiredStringRejectsNullValues() {
        val cursor = cursor(columns = linkedMapOf("name" to 0), values = listOf(null))

        val exception = assertThrows(ResolverException::class.java) {
            cursor.requireString("name")
        }
        assertEquals("Cursor.getStringOrNull() for name returned null", exception.message)
    }

    private fun cursor(
        moveToFirst: Boolean = true,
        columns: Map<String, Int> = emptyMap(),
        values: List<Any?> = emptyList(),
        columnFailure: IllegalArgumentException? = null
    ): Cursor {
        val handler = java.lang.reflect.InvocationHandler { proxy, method, arguments ->
            when (method.name) {
                "moveToFirst" -> moveToFirst
                "getColumnIndex" -> columns[arguments!![0] as String] ?: -1
                "getColumnIndexOrThrow" -> {
                    columnFailure?.let { throw it }
                    columns[arguments!![0] as String]
                        ?: throw IllegalArgumentException("Unknown column ${arguments[0]}")
                }
                "isNull" -> values[arguments!![0] as Int] == null
                "getInt" -> (values[arguments!![0] as Int] as Number).toInt()
                "getLong" -> (values[arguments!![0] as Int] as Number).toLong()
                "getString" -> values[arguments!![0] as Int] as String?
                "toString" -> "FakeCursor"
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === arguments!![0]
                else -> primitiveDefault(method.returnType)
            }
        }
        return Proxy.newProxyInstance(
            Cursor::class.java.classLoader, arrayOf(Cursor::class.java), handler
        ) as Cursor
    }

    private fun primitiveDefault(type: Class<*>): Any? = when (type) {
        java.lang.Boolean.TYPE -> false
        java.lang.Byte.TYPE -> 0.toByte()
        java.lang.Short.TYPE -> 0.toShort()
        java.lang.Integer.TYPE -> 0
        java.lang.Long.TYPE -> 0L
        java.lang.Float.TYPE -> 0F
        java.lang.Double.TYPE -> 0.0
        java.lang.Character.TYPE -> 0.toChar()
        else -> null
    }
}
