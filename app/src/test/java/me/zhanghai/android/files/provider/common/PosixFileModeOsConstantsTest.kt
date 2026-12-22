/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.attribute.FileAttribute
import java8.nio.file.attribute.PosixFilePermission
import org.junit.Assert.*
import org.junit.Test

class PosixFileModeOsConstantsTest {
    @Test fun permissionSetConvertsToModeAndBack() {
        val permissions = setOf(
            PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE,
            PosixFilePermission.OWNER_EXECUTE, PosixFilePermission.GROUP_READ,
            PosixFilePermission.GROUP_EXECUTE
        )
        val mode = permissions.toMode()
        assertEquals("rwxr-x---", mode.toModeString())
        assertEquals(permissions, mode.toPermissions())
    }

    @Test fun specialBitsUseUpperAndLowerModeCharacters() {
        assertEquals("--S--S--T", setOf(
            PosixFileModeBit.SET_USER_ID, PosixFileModeBit.SET_GROUP_ID, PosixFileModeBit.STICKY
        ).toModeString())
        assertEquals("--s--s--t", setOf(
            PosixFileModeBit.SET_USER_ID, PosixFileModeBit.OWNER_EXECUTE,
            PosixFileModeBit.SET_GROUP_ID, PosixFileModeBit.GROUP_EXECUTE,
            PosixFileModeBit.STICKY, PosixFileModeBit.OTHERS_EXECUTE
        ).toModeString())
    }

    @Test fun modeAttributeRoundTripsAndWrongAttributeIsRejected() {
        val mode = setOf(PosixFileModeBit.OWNER_READ)
        assertEquals(mode, PosixFileMode.fromAttribute(mode.toAttribute()))
        assertEquals(mode, PosixFileMode.fromAttributes(arrayOf(mode.toAttribute())))
        assertNull(PosixFileMode.fromAttributes(emptyArray()))
        val wrong = object : FileAttribute<String> {
            override fun name() = "wrong"
            override fun value() = "value"
        }
        assertThrows(UnsupportedOperationException::class.java) { PosixFileMode.fromAttribute(wrong) }
    }
}
