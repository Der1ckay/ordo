/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import me.zhanghai.android.files.settings.ChoicePictogramDrawable.Kind
import me.zhanghai.android.files.settings.VisualListPreference.Style
import org.junit.Assert.assertEquals
import org.junit.Test

class VisualListPreferenceTest {
    @Test
    fun mapsEveryNightModeValueForDialogAndIcon() {
        assertEquals(Kind.NIGHT_OFF, VisualListPreference.kindFor(Style.NIGHT_MODE, "1", false))
        assertEquals(Kind.NIGHT_ON, VisualListPreference.kindFor(Style.NIGHT_MODE, "2", false))
        assertEquals(Kind.NIGHT_TIME, VisualListPreference.kindFor(Style.NIGHT_MODE, "3", false))
        assertEquals(Kind.NIGHT_BATTERY, VisualListPreference.kindFor(Style.NIGHT_MODE, "4", false))
        assertEquals(Kind.NIGHT_FOLLOW, VisualListPreference.kindFor(Style.NIGHT_MODE, "unexpected", false))

        assertEquals(Kind.NIGHT_FOLLOW, VisualListPreference.kindFor(Style.NIGHT_MODE, "3", true))
        assertEquals(Kind.NIGHT_ON, VisualListPreference.kindFor(Style.NIGHT_MODE, "4", true))
    }

    @Test
    fun mapsEveryOtherVisualPreferenceStyleIncludingFallbacks() {
        val cases = listOf(
            Triple(Style.MOTION, "subtle", Kind.MOTION_SUBTLE),
            Triple(Style.MOTION, "off", Kind.MOTION_OFF),
            Triple(Style.MOTION, "full", Kind.MOTION_FULL),
            Triple(Style.AI_SPEED, "turbo", Kind.AI_TURBO),
            Triple(Style.AI_SPEED, "eco", Kind.AI_ECO),
            Triple(Style.AI_SPEED, "balanced", Kind.AI_BALANCED),
            Triple(Style.TRASH_RETENTION, "7", Kind.TRASH_SHORT),
            Triple(Style.TRASH_RETENTION, "30", Kind.TRASH_MEDIUM),
            Triple(Style.TRASH_RETENTION, "90", Kind.TRASH_LONG),
            Triple(Style.TRASH_RETENTION, "0", Kind.TRASH_NEVER),
            Triple(Style.FILE_NAME_ELLIPSIZE, "0", Kind.ELLIPSIZE_START),
            Triple(Style.FILE_NAME_ELLIPSIZE, "1", Kind.ELLIPSIZE_MIDDLE),
            Triple(Style.FILE_NAME_ELLIPSIZE, "3", Kind.ELLIPSIZE_MARQUEE),
            Triple(Style.FILE_NAME_ELLIPSIZE, "2", Kind.ELLIPSIZE_END),
            Triple(Style.APK_ACTION, "1", Kind.APK_VIEW),
            Triple(Style.APK_ACTION, "2", Kind.APK_ASK),
            Triple(Style.APK_ACTION, "0", Kind.APK_INSTALL),
            Triple(Style.HOME_HEADER, "bottom", Kind.HEADER_BOTTOM),
            Triple(Style.HOME_HEADER, "top", Kind.HEADER_TOP)
        )
        cases.forEach { (style, value, expected) ->
            assertEquals("$style/$value", expected, VisualListPreference.kindFor(style, value, false))
        }
    }
}
