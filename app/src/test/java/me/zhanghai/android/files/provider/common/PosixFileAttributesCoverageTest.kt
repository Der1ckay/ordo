/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.attribute.FileTime
import java8.nio.file.attribute.PosixFilePermission
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PosixFileAttributesCoverageTest {
    private class Attributes(
        private val fileType: PosixFileType,
        private val fileMode: Set<PosixFileModeBit>?
    ) : PosixFileAttributes {
        override fun type(): PosixFileType = fileType
        override fun lastModifiedTime(): FileTime = FileTime.fromMillis(0)
        override fun lastAccessTime(): FileTime = FileTime.fromMillis(0)
        override fun creationTime(): FileTime = FileTime.fromMillis(0)
        override fun size(): Long = 0
        override fun fileKey() = ByteString.EMPTY
        override fun owner(): PosixUser? = null
        override fun group(): PosixGroup? = null
        override fun mode(): Set<PosixFileModeBit>? = fileMode
        override fun seLinuxContext(): ByteString? = null
    }

    @Test fun typePredicatesAndOtherAreDerivedFromType() {
        val regular = Attributes(PosixFileType.REGULAR_FILE, emptySet())
        val directory = Attributes(PosixFileType.DIRECTORY, emptySet())
        val link = Attributes(PosixFileType.SYMBOLIC_LINK, emptySet())
        val other = Attributes(PosixFileType.SOCKET, emptySet())

        assertTrue(regular.isRegularFile)
        assertTrue(directory.isDirectory)
        assertTrue(link.isSymbolicLink)
        assertFalse(regular.isOther)
        assertTrue(other.isOther)
    }

    @Test fun permissionsConvertModeAndPreserveNull() {
        assertEquals(
            setOf(PosixFilePermission.OWNER_WRITE, PosixFilePermission.OTHERS_READ),
            Attributes(
                PosixFileType.REGULAR_FILE,
                setOf(PosixFileModeBit.OWNER_WRITE, PosixFileModeBit.OTHERS_READ)
            ).permissions()
        )
        assertNull(Attributes(PosixFileType.REGULAR_FILE, null).permissions())
    }
}
