/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.attribute.FileTime
import java8.nio.file.attribute.GroupPrincipal
import java8.nio.file.attribute.PosixFilePermission
import java8.nio.file.attribute.UserPrincipal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class PosixFileAttributeViewCoverageTest {
    private class Attributes(private val user: PosixUser?) : PosixFileAttributes {
        override fun type() = PosixFileType.REGULAR_FILE
        override fun lastModifiedTime(): FileTime = FileTime.fromMillis(1)
        override fun lastAccessTime(): FileTime = FileTime.fromMillis(2)
        override fun creationTime(): FileTime = FileTime.fromMillis(3)
        override fun size(): Long = 4
        override fun fileKey() = ByteString.EMPTY
        override fun owner(): PosixUser? = user
        override fun group(): PosixGroup? = null
        override fun mode(): Set<PosixFileModeBit>? = emptySet()
        override fun seLinuxContext(): ByteString? = null
    }

    private class View(private val attributes: PosixFileAttributes) : PosixFileAttributeView {
        var assignedOwner: PosixUser? = null
        var assignedGroup: PosixGroup? = null
        var assignedMode: Set<PosixFileModeBit>? = null

        override fun name(): String = "posix"
        override fun readAttributes(): PosixFileAttributes = attributes
        override fun setTimes(
            lastModifiedTime: FileTime?,
            lastAccessTime: FileTime?,
            createTime: FileTime?
        ) = Unit
        override fun setOwner(owner: PosixUser) { assignedOwner = owner }
        override fun setGroup(group: PosixGroup) { assignedGroup = group }
        override fun setMode(mode: Set<PosixFileModeBit>) { assignedMode = mode }
        override fun setSeLinuxContext(context: ByteString) = Unit
        override fun restoreSeLinuxContext() = Unit
    }

    @Test fun defaultsReadAndForwardConcreteOwnerAndGroup() {
        val expectedOwner = PosixUser(10, "owner".toByteString())
        val expectedGroup = PosixGroup(20, "group".toByteString())
        val view = View(Attributes(expectedOwner))

        assertSame(expectedOwner, view.getOwner())
        view.setOwner(expectedOwner as UserPrincipal)
        view.setGroup(expectedGroup as GroupPrincipal)
        assertSame(expectedOwner, view.assignedOwner)
        assertSame(expectedGroup, view.assignedGroup)
    }

    @Test fun defaultsRejectForeignPrincipalImplementations() {
        val view = View(Attributes(null))
        val user = object : UserPrincipal {
            override fun getName() = "foreign-user"
            override fun toString() = "foreign-user"
        }
        val group = object : GroupPrincipal {
            override fun getName() = "foreign-group"
            override fun toString() = "foreign-group"
        }

        assertEquals("foreign-user", assertThrows(UnsupportedOperationException::class.java) {
            view.setOwner(user)
        }.message)
        assertEquals("foreign-group", assertThrows(UnsupportedOperationException::class.java) {
            view.setGroup(group)
        }.message)
    }

    @Test fun permissionDefaultConvertsToModeBits() {
        val view = View(Attributes(null))

        view.setPermissions(setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.GROUP_WRITE))

        assertEquals(setOf(PosixFileModeBit.OWNER_READ, PosixFileModeBit.GROUP_WRITE), view.assignedMode)
    }
}
