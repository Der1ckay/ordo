/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.theme.custom

import com.google.android.material.color.DynamicColors
import java.util.Locale

/**
 * The user's own accent colour (Settings.ACCENT == [VALUE], the colour itself in Settings.ACCENT_CUSTOM_COLOR).
 * Material derives the readable colour roles from it (CustomThemeHelper); AccentContrastTest measures them against
 * Ordo's backgrounds for every swatch below and for awkward colours. No Android types here, so it is unit-tested.
 */
object CustomAccent {
    const val VALUE = "custom"

    /** Material recolours a theme at run time on Android 13+ and on the Android 12 devices it knows to support it. */
    val isAvailable: Boolean
        get() = DynamicColors.isDynamicColorAvailable()

    /** A two-colour pair of Combo Studio's catalogue (CC0): [accent] is its more saturated colour. */
    class Combo(val id: Int, accent: Int, partner: Int) {
        val accent = accent or 0xFF000000.toInt()
        val partner = partner or 0xFF000000.toInt()
    }

    /**
     * The swatches of the picker: one row per hue family (same order as R.array.settings_accent_custom_hues), one pair
     * per Combo Studio style (neon, tonal, complement, split). Picked from https://combo.it-handwerk-stuttgart.de
     * for a clear hue at medium lightness; bundled, Ordo loads nothing from the network. Only the accent colours
     * the theme, the partner is shown beside it: Ordo's surfaces stay its own.
     */
    val COMBOS: List<List<Combo>> = listOf(
        // red
        Combo(429279, 0xEB0220, 0xFEEDEC), Combo(371940, 0xD9043F, 0xF6E5E8), Combo(290748, 0xFE9A8A, 0x152224), Combo(422146, 0xD11D1A, 0xA2FAE2),
        // orange
        Combo(186767, 0xC94801, 0xFEEFE9), Combo(252755, 0xFFA31D, 0x2C1D0B), Combo(49731, 0xFE9F50, 0x101B20), Combo(304885, 0xFA9F77, 0x0E1413),
        // yellow
        Combo(98001, 0xFDA811, 0x17140F), Combo(81315, 0xCABE08, 0x2F2912), Combo(32626, 0xF2B01B, 0x0E244C), Combo(77195, 0xE3B708, 0x1A0821),
        // lime
        Combo(31186, 0x94D404, 0x13170E), Combo(56762, 0xADCC09, 0x1B1C08), Combo(8229, 0xC1C41D, 0x18152C), Combo(93365, 0xA7F904, 0x11253C),
        // green
        Combo(59682, 0x42E20F, 0x0B0E0B), Combo(20298, 0x21DF64, 0x20371A), Combo(37021, 0x83D608, 0x2B1931), Combo(7502, 0x15DE8B, 0x3A241E),
        // teal
        Combo(52259, 0x12DC97, 0x0F1210), Combo(69419, 0x0ADCAF, 0x113529), Combo(33477, 0x1BD9C1, 0x4B2428), Combo(44435, 0x22FCAA, 0x692B1D),
        // cyan
        Combo(69196, 0x0CD5ED, 0x0A1314), Combo(156284, 0x08D8CB, 0x132B26), Combo(77011, 0x08D7DA, 0x462028), Combo(36705, 0x1BFEED, 0x27160E),
        // blue
        Combo(188450, 0x0775DE, 0xE8F2FD), Combo(53139, 0x15D0FE, 0x173541), Combo(11369, 0x46C7FF, 0x3F2415), Combo(302792, 0x72C1FB, 0x272417),
        // indigo
        Combo(149734, 0x6D43FF, 0xEDECFE), Combo(34797, 0x5255FE, 0xE3E6F5), Combo(466779, 0xA7B3FD, 0x16160F), Combo(546479, 0x245CFE, 0xC9FE1E),
        // violet
        Combo(52262, 0xB506FB, 0xF9EEFE), Combo(64009, 0x931EFE, 0xE6E3F7), Combo(289037, 0xA00BEA, 0xE2F02A), Combo(385485, 0x783AFD, 0xF9DFC8),
        // magenta
        Combo(42423, 0xBC11ED, 0xFAEDFE), Combo(137726, 0xA71BD5, 0xF2E2FB), Combo(239280, 0xC418CA, 0xB8FF9E), Combo(4251, 0xC112A9, 0xF0EC5F),
        // pink
        Combo(271473, 0xDF038F, 0xFEEEF6), Combo(116157, 0xD51670, 0xF8E5EC), Combo(295258, 0xC80D84, 0xABFAC8), Combo(124441, 0xDC044B, 0xB1FCCF)
    ).chunked(4)

    /** "#RRGGBB" or "RRGGBB" (any case, spaces around it ignored) as an opaque colour; null for anything else. */
    fun parseHex(text: String): Int? {
        val digits = text.trim().removePrefix("#")
        if (digits.length != 6 || !digits.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return digits.toInt(16) or 0xFF000000.toInt()
    }

    /**
     * The colour a stored accent really shows, or null: the accent is not "custom", its colour is unreadable (a
     * damaged or cut-off backup), or this device cannot recolour a theme. Theme and settings both ask here, so the
     * settings never name a custom colour that is not on screen.
     */
    fun resolve(accent: String?, hex: String?, available: Boolean = isAvailable): Int? =
        if (accent == VALUE && available) hex?.let { parseHex(it) } else null

    /** A complete entry that is no colour. A shorter one is still being typed and no error yet. */
    fun isCompleteButInvalid(text: String): Boolean =
        parseHex(text) == null && text.trim().removePrefix("#").length >= 6

    fun toHex(color: Int): String = String.format(Locale.ROOT, "#%06X", color and 0xFFFFFF)
}
