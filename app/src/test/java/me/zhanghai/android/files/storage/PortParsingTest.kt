package me.zhanghai.android.files.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PortParsingTest {
    @Test
    fun emptyUsesDefault() = assertEquals(22, parsePort(null, 22))

    @Test
    fun validRange() {
        assertEquals(1, parsePort("1", 22))
        assertEquals(65535, parsePort("65535", 22))
    }

    @Test
    fun invalid() {
        listOf("0", "-1", "65536", "99999999999", "abc").forEach { assertNull(it, parsePort(it, 22)) }
    }
}
