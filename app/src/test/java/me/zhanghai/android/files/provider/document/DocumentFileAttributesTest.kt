/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.document

import android.os.Parcel
import android.os.Parcelable
import java8.nio.file.attribute.FileTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class DocumentFileAttributesTest {
    @Test
    fun constructorValuesIncludingDocumentFlagsAreExposed() {
        val modified = FileTime.fromMillis(54321)
        val key = TestParcelable
        val attributes = DocumentFileAttributes(modified, "application/octet-stream", 321L, key, 7)

        assertEquals(modified, attributes.lastModifiedTime())
        assertEquals(modified, attributes.lastAccessTime())
        assertEquals(modified, attributes.creationTime())
        assertEquals("application/octet-stream", attributes.mimeType())
        assertEquals(321L, attributes.size())
        assertSame(key, attributes.fileKey())
        assertEquals(7, attributes.flags())
    }

    private object TestParcelable : Parcelable {
        override fun describeContents(): Int = 0

        override fun writeToParcel(destination: Parcel, flags: Int) = Unit
    }
}
