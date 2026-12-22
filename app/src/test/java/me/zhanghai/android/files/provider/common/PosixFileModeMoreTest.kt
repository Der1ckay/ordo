/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java8.nio.file.attribute.PosixFilePermission
import org.junit.Assert.*
import org.junit.Test

class PosixFileModeMoreTest {
    @Test fun modeStringRendersOrdinaryPermissionsWithoutOsConstants() {
        val mode = setOf(
            PosixFileModeBit.OWNER_READ,
            PosixFileModeBit.OWNER_WRITE,
            PosixFileModeBit.OWNER_EXECUTE,
            PosixFileModeBit.GROUP_READ,
            PosixFileModeBit.GROUP_EXECUTE,
            PosixFileModeBit.OTHERS_READ
        )

        assertEquals("rwxr-xr--", mode.toModeString())
        assertEquals("---------", emptySet<PosixFileModeBit>().toModeString())
    }

    @Test fun modeStringRendersSpecialBitsWithAndWithoutExecuteBits() {
        assertEquals(
            "--S--S--T",
            setOf(
                PosixFileModeBit.SET_USER_ID,
                PosixFileModeBit.SET_GROUP_ID,
                PosixFileModeBit.STICKY
            ).toModeString()
        )
        assertEquals(
            "--s--s--t",
            setOf(
                PosixFileModeBit.SET_USER_ID,
                PosixFileModeBit.SET_GROUP_ID,
                PosixFileModeBit.STICKY,
                PosixFileModeBit.OWNER_EXECUTE,
                PosixFileModeBit.GROUP_EXECUTE,
                PosixFileModeBit.OTHERS_EXECUTE
            ).toModeString()
        )
    }

    @Test fun permissionConversionCoversEveryConstantAndRejectsSpecialModeBits() {
        val permissions = PosixFilePermission.values().toSet()
        val mode = permissions.toMode()

        assertEquals(9, mode.size)
        assertEquals(permissions, mode.toPermissions())
        assertThrows(UnsupportedOperationException::class.java) {
            setOf(PosixFileModeBit.SET_USER_ID).toPermissions()
        }
    }

    @Test fun modeAttributeAndAttributeArrayPreserveTheProvidedSet() {
        val first = setOf(PosixFileModeBit.OWNER_READ)
        val second = setOf(PosixFileModeBit.OWNER_WRITE)

        assertSame(first, PosixFileMode.fromAttribute(first.toAttribute()))
        assertNull(PosixFileMode.fromAttributes(emptyArray()))
        assertSame(
            second,
            PosixFileMode.fromAttributes(arrayOf(first.toAttribute(), second.toAttribute()))
        )
    }
}
