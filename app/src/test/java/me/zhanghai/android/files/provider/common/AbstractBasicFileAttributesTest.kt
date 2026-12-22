/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import android.os.Parcel
import android.os.Parcelable
import java8.nio.file.attribute.FileTime
import org.junit.Assert.*
import org.junit.Test

class AbstractBasicFileAttributesTest {
    private object Key : Parcelable {
        override fun describeContents() = 0
        override fun writeToParcel(dest: Parcel, flags: Int) = Unit
    }
    private class Attributes(override val type: BasicFileType) : AbstractBasicFileAttributes() {
        override val lastModifiedTime = FileTime.fromMillis(10)
        override val lastAccessTime = FileTime.fromMillis(20)
        override val creationTime = FileTime.fromMillis(30)
        override val size = 40L
        override val fileKey: Parcelable = Key
        override fun describeContents() = 0
        override fun writeToParcel(dest: Parcel, flags: Int) = Unit
    }

    @Test fun timesSizeAndKeyAreReturned() {
        val attributes = Attributes(BasicFileType.REGULAR_FILE)
        assertEquals(10, attributes.lastModifiedTime().toMillis())
        assertEquals(20, attributes.lastAccessTime().toMillis())
        assertEquals(30, attributes.creationTime().toMillis())
        assertEquals(40, attributes.size())
        assertSame(Key, attributes.fileKey())
    }

    @Test fun eachBasicTypeSetsExactlyItsPredicate() {
        val regular = Attributes(BasicFileType.REGULAR_FILE)
        assertTrue(regular.isRegularFile)
        assertFalse(regular.isDirectory || regular.isSymbolicLink || regular.isOther)
        assertTrue(Attributes(BasicFileType.DIRECTORY).isDirectory)
        assertTrue(Attributes(BasicFileType.SYMBOLIC_LINK).isSymbolicLink)
        assertTrue(Attributes(BasicFileType.OTHER).isOther)
    }

    @Test fun epochExtensionReturnsZeroMillis() {
        assertEquals(0, FileTime::class.EPOCH.toMillis())
    }

    @Test fun encryptionDefaultsFalseAndUsesMarkerInterface() {
        assertFalse(Attributes(BasicFileType.REGULAR_FILE).isEncrypted())
        val encrypted = object : EncryptedFileAttributes { override fun isEncrypted() = true }
        val attributes = object : java8.nio.file.attribute.BasicFileAttributes,
            EncryptedFileAttributes by encrypted {
            override fun lastModifiedTime() = FileTime.fromMillis(0)
            override fun lastAccessTime() = FileTime.fromMillis(0)
            override fun creationTime() = FileTime.fromMillis(0)
            override fun isRegularFile() = true
            override fun isDirectory() = false
            override fun isSymbolicLink() = false
            override fun isOther() = false
            override fun size() = 0L
            override fun fileKey(): Any? = null
        }
        assertTrue(attributes.isEncrypted())
    }
}
