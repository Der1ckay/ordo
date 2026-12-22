/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.theme.custom

import me.zhanghai.android.files.settings.SwatchRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CustomAccentTest {
    private val repo = File(System.getProperty("user.dir")!!).let { if (File(it, "README.md").exists()) it else it.parentFile!! }
    private val prefs = File(repo, "app/src/main/res/values/donottranslate_ordo_prefs.xml").readText()

    @Test
    fun hexCodesAreReadWithAndWithoutHashInAnyCase() {
        assertEquals(0xFF1D4ED8.toInt(), CustomAccent.parseHex("#1D4ED8"))
        assertEquals(0xFF1D4ED8.toInt(), CustomAccent.parseHex("1d4ed8"))
        assertEquals(0xFF1D4ED8.toInt(), CustomAccent.parseHex("  #1d4Ed8 "))
        assertEquals(0xFF000000.toInt(), CustomAccent.parseHex("#000000"))
        assertEquals(0xFFFFFFFF.toInt(), CustomAccent.parseHex("FFFFFF"))
    }

    @Test
    fun anythingElseIsNoColour() {
        for (text in listOf("", "#", "#12345", "#1234567", "12345G", "#12 456", "12#456", "##12345", "#FFF", "-12345", "+12345", "١٢٣٤٥٦", "#FF1D4ED8")) {
            assertNull(text, CustomAccent.parseHex(text))
        }
    }

    /** Theme and settings both ask this: "custom" counts only with a readable colour on a device that can show it. */
    @Test
    fun customAppliesOnlyWithAReadableColourOnACapableDevice() {
        assertEquals(0xFF1D4ED8.toInt(), CustomAccent.resolve("custom", "#1D4ED8", available = true))
        // A damaged or cut-off backup.
        for (hex in listOf(null, "", "#1D4E", "#1D4ED8FF", "blue", "#GGGGGG")) {
            assertNull("$hex", CustomAccent.resolve("custom", hex, available = true))
        }
        assertNull(CustomAccent.resolve("custom", "#1D4ED8", available = false))
        for (accent in listOf(null, "aurora", "orange", "ordo", "Custom")) {
            assertNull("$accent", CustomAccent.resolve(accent, "#1D4ED8", available = true))
        }
    }

    @Test
    fun anEntryStillBeingTypedIsNoErrorYet() {
        for (text in listOf("", "#", "#1", "#12345", "12345", " #1234 ")) {
            assertTrue(text, !CustomAccent.isCompleteButInvalid(text))
        }
        for (text in listOf("#1D4ED8", "1d4ed8")) assertTrue(text, !CustomAccent.isCompleteButInvalid(text))
        for (text in listOf("12#456", "#12#456", "1234567", "#12345G")) {
            assertTrue(text, CustomAccent.isCompleteButInvalid(text))
        }
    }

    @Test
    fun aColourSurvivesBeingStored() {
        for (color in CustomAccent.COMBOS.flatten().map { it.accent } + listOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFF00000A.toInt())) {
            assertEquals(color, CustomAccent.parseHex(CustomAccent.toHex(color)))
        }
        assertEquals("#00000A", CustomAccent.toHex(0xFF00000A.toInt()))
        // An alpha channel is not stored: the accent is always opaque.
        assertEquals("#1D4ED8", CustomAccent.toHex(0x801D4ED8.toInt()))
    }

    @Test
    fun theStoredDefaultIsAColour() {
        val default = Regex("""<string name="pref_default_value_accent_custom_color">(.*?)</string>""").find(prefs)!!.groupValues[1]
        assertNotNull(default, CustomAccent.parseHex(default))
    }

    /** Stored accents of earlier versions keep their meaning: "custom" is a new value beside them, not one of them. */
    @Test
    fun thePresetsStayAsTheyWere() {
        val presets = Regex("""<string-array name="pref_entry_values_accent">(.*?)</string-array>""", RegexOption.DOT_MATCHES_ALL)
            .find(prefs)!!.groupValues[1].let { Regex("<item>(.*?)</item>").findAll(it).map { m -> m.groupValues[1] }.toList() }
        // Orange came sixth, after the five that existing users may have stored.
        assertEquals(listOf("aurora", "blue", "mint", "violet", "amber", "orange"), presets)
        assertTrue(prefs.contains("""<string name="pref_default_value_accent">aurora</string>"""))
        // Ordo Musik's or Ordo Video's "custom" on a device that cannot show it (CustomThemeHelper leaves it out of
        // the list there) follows Ordo; where it can be shown it is the app's own accent.
        assertNull(AppAccent.own(CustomAccent.VALUE, presets))
        assertEquals(CustomAccent.VALUE, AppAccent.own(CustomAccent.VALUE, presets + CustomAccent.VALUE))
    }

    @Test
    fun theGridIsTwelveHueFamiliesOfFourDistinctPairs() {
        assertEquals(12, CustomAccent.COMBOS.size)
        assertTrue(CustomAccent.COMBOS.all { it.size == 4 })
        val all = CustomAccent.COMBOS.flatten()
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(all.size, all.map { it.accent }.toSet().size)
        assertTrue(all.all { it.id in 1..1_000_000 && it.accent ushr 24 == 0xFF && it.partner ushr 24 == 0xFF })
        // Combo Studio's own promise for every pair; a copying mistake in a hex code would most likely break it.
        for (combo in all) {
            assertTrue("combo ${combo.id}", contrast(combo.accent, combo.partner) >= 3.0)
        }
    }

    /** The swatch row: 55 dp fields on the width left of a 320, 360 and 412 dp wide phone (minus 77.5 dp). */
    @Test
    fun swatchesSplitIntoEqualLinesInsteadOfLeavingOneAlone() {
        for ((width, six, seven) in listOf(Triple(242, 3, 4), Triple(282, 3, 4), Triple(334, 6, 4), Triple(700, 6, 7))) {
            assertEquals("6 on $width", six, SwatchRows.perLine(6, width, 55))
            assertEquals("7 on $width", seven, SwatchRows.perLine(7, width, 55))
        }
        assertEquals(1, SwatchRows.perLine(6, 40, 55))
        assertEquals(6, SwatchRows.perLine(6, 0, 55))
    }

    /**
     * Every language that has the picker's texts has all of them, and the ones with little room stay short: the
     * dialog's button must fit beside "Cancel" in one line, the title and the field's label in one line of a 280 dp
     * wide dialog. Longer texts (summary, note, helper, error, source) are paragraphs that may wrap.
     */
    @Test
    fun thePickersTextsAreCompleteAndShortInEveryLanguage() {
        val names = listOf("title", "summary", "note", "hex", "hex_helper", "hex_error", "apply", "swatch", "source")
        val files = File(repo, "app/src/main/res").listFiles { dir -> dir.name.startsWith("values") }!!
            .map { File(it, "settings_ordo_strings.xml") }.filter { it.exists() && it.readText().contains("settings_accent_title") }
        assertTrue(files.size >= 4)
        for (file in files) {
            val text = file.readText()
            val locale = file.parentFile!!.name
            val strings = names.associateWith { name ->
                Regex("""<string name="settings_accent_custom_$name">(.*?)</string>""").find(text)?.groupValues?.get(1)
                    ?: error("$locale lacks settings_accent_custom_$name")
            }
            val hues = Regex("""<string-array name="settings_accent_custom_hues">(.*?)</string-array>""", RegexOption.DOT_MATCHES_ALL)
                .find(text)!!.groupValues[1].let { Regex("<item>(.*?)</item>").findAll(it).map { m -> m.groupValues[1] }.toList() }
            assertEquals(locale, CustomAccent.COMBOS.size, hues.size)
            for ((name, value) in strings + hues.mapIndexed { index, hue -> "hue $index" to hue }) {
                assertTrue("$locale $name is blank or padded", value.isNotBlank() && value == value.trim() && "  " !in value)
            }
            // CJK characters are about twice as wide as Latin ones.
            fun width(value: String) = value.sumOf { (if (it.code >= 0x2E80) 2 else 1).toInt() }
            assertTrue("$locale apply", width(strings.getValue("apply")) <= 20)
            assertTrue("$locale title", width(strings.getValue("title")) <= 28)
            assertTrue("$locale hex", width(strings.getValue("hex")) <= 28)
            assertTrue("$locale hues", hues.all { width(it) <= 12 })
            for (placeholder in listOf("%1\$s", "%2\$d", "%3\$d")) {
                assertTrue("$locale swatch $placeholder", strings.getValue("swatch").contains(placeholder))
            }
            assertTrue("$locale helper example", strings.getValue("hex_helper").contains("#1D4ED8"))
        }
    }

    // https://www.w3.org/TR/WCAG22/#dfn-contrast-ratio
    private fun contrast(a: Int, b: Int): Double {
        fun luminance(color: Int): Double {
            fun linear(shift: Int): Double {
                val srgb = ((color shr shift) and 0xFF) / 255.0
                return if (srgb <= 0.04045) srgb / 12.92 else Math.pow((srgb + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * linear(16) + 0.7152 * linear(8) + 0.0722 * linear(0)
        }
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }
}
