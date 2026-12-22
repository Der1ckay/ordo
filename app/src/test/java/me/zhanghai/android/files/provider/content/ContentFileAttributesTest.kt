/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.content

import android.os.Parcel
import android.os.Parcelable
import java8.nio.file.attribute.FileTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentFileAttributesTest {
    @Test
    fun constructorValuesAndDerivedBasicAttributesAreExposed() {
        val modified = FileTime.fromMillis(12345)
        val key = TestParcelable
        val attributes = ContentFileAttributes(modified, "text/plain", 99L, key)

        assertEquals(modified, attributes.lastModifiedTime())
        assertEquals(modified, attributes.lastAccessTime())
        assertEquals(modified, attributes.creationTime())
        assertEquals("text/plain", attributes.mimeType())
        assertEquals(99L, attributes.size())
        assertSame(key, attributes.fileKey())
        assertTrue(attributes.isRegularFile)
        assertFalse(attributes.isDirectory)
        assertFalse(attributes.isSymbolicLink)
        assertFalse(attributes.isOther)
    }

    private object TestParcelable : Parcelable {
        override fun describeContents(): Int = 0

        override fun writeToParcel(destination: Parcel, flags: Int) = Unit
    }
}
