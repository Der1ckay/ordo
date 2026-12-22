/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import android.os.Parcel
import android.os.Parcelable
import java8.nio.file.attribute.FileTime
import java8.nio.file.attribute.PosixFilePermission
import org.junit.Assert.*
import org.junit.Test

class AbstractPosixFileAttributesOsConstantsTest {
    private object Key : Parcelable {
        override fun describeContents() = 0
        override fun writeToParcel(dest: Parcel, flags: Int) = Unit
    }
    private class Attributes(override val type: PosixFileType) : AbstractPosixFileAttributes() {
        override val lastModifiedTime = FileTime.fromMillis(1)
        override val lastAccessTime = FileTime.fromMillis(2)
        override val creationTime = FileTime.fromMillis(3)
        override val size = 4L
        override val fileKey: Parcelable = Key
        override val owner = PosixUser(1, "owner".toByteString())
        override val group = PosixGroup(2, "group".toByteString())
        override val mode = setOf(PosixFileModeBit.OWNER_READ)
        override val seLinuxContext = "u:r:test:s0".toByteString()
        override fun describeContents() = 0
        override fun writeToParcel(dest: Parcel, flags: Int) = Unit
    }

    @Test fun posixFieldsAndDerivedPredicatesAreReturned() {
        val attributes = Attributes(PosixFileType.REGULAR_FILE)
        assertTrue(attributes.isRegularFile)
        assertFalse(attributes.isDirectory || attributes.isSymbolicLink || attributes.isOther)
        assertEquals("owner", attributes.owner()!!.name)
        assertEquals("group", attributes.group()!!.name)
        assertEquals(setOf(PosixFilePermission.OWNER_READ), attributes.permissions())
        assertEquals("u:r:test:s0", attributes.seLinuxContext().toString())
        assertEquals(4L, attributes.size())
        assertSame(Key, attributes.fileKey())
    }

    @Test fun basicAttributesMapToPosixFileTypes() {
        assertEquals(PosixFileType.DIRECTORY, Attributes(PosixFileType.DIRECTORY).posixFileType)
        assertEquals(PosixFileType.SYMBOLIC_LINK, Attributes(PosixFileType.SYMBOLIC_LINK).posixFileType)
        assertEquals(PosixFileType.UNKNOWN, Attributes(PosixFileType.UNKNOWN).posixFileType)
    }
}
