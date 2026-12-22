/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.file

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

class FolderColorTest {
    @Test fun ownThenDefaultThenUnchangedTheme() {
        for (night in listOf(false, true)) {
            assertEquals(FolderColor.RED.tint(night), folderIconColor("red", "blue", night))
            assertEquals(FolderColor.BLUE.tint(night), folderIconColor(null, "blue", night))
            assertEquals(FolderColor.BLUE.tint(night), folderIconColor("unknown", "blue", night))
            assertEquals(FolderColor.BLUE.tint(night), folderIconColor("theme", "blue", night))
            assertNull(folderIconColor(null, "theme", night))
            assertNull(folderIconColor(null, "corrupt", night))
        }
    }

    @Test fun eightStableColorsHaveSeparateOpaqueLightAndDarkValues() {
        assertEquals(listOf("theme", "yellow", "orange", "red", "pink", "purple", "blue", "teal", "green"),
            FolderColor.entries.map { it.value })
        for (color in FolderColor.entries.drop(1)) {
            assertEquals(255, color.tint(false)!! ushr 24)
            assertEquals(255, color.tint(true)!! ushr 24)
            assertNotEquals(color.tint(false), color.tint(true))
        }
    }

    @Test fun contrastOnActualSurfacesAndSelectedRows() {
        val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/values/ordo_m3_colors.xml")).getElementsByTagName("color")
        val resources = (0 until xml.length).map { xml.item(it) as Element }.associate {
            it.getAttribute("name") to it.textContent
        }
        val light = listOf(0xFFFFFF) + resources.filterKeys {
            it.startsWith("ordo_surface") && it != "ordo_surface_inverse"
        }.values.map { it.removePrefix("#").toInt(16) }
        val dark = listOf(0x000000, 0x202124) + resources.filterKeys {
            (it.startsWith("ordo_dark_surface") && it != "ordo_dark_surface_inverse") || it.startsWith("ordo_black_surface")
        }.values.map { it.removePrefix("#").toInt(16) }
        checkContrast(light, false)
        checkContrast(dark, true)
        // Conservative envelope around Material You's neutral list surfaces: even each channel at 0xD0
        // in light mode, or 0x40 in dark mode. Selection overlays any RGB accent at the app's 12% alpha.
        checkContrast(listOf(0xD0D0D0), false)
        checkContrast(listOf(0x404040), true)
    }

    private fun checkContrast(backgrounds: List<Int>, night: Boolean) {
        for (color in FolderColor.entries.drop(1)) {
            for (background in backgrounds) {
                for (accent in listOf(0x000000, 0xFFFFFF, 0xFF0000, 0x00FF00, 0x0000FF)) {
                    for (alpha in listOf(0.0, 0.12)) {
                        val selected = (listOf(16, 8, 0).sumOf { shift ->
                            ((((background shr shift) and 255) * (1 - alpha) +
                                ((accent shr shift) and 255) * alpha).toInt() shl shift)
                        })
                        val ratio = contrast(color.tint(night)!!, selected)
                        assertTrue("${color.value} night=$night background=${selected.toString(16)}: $ratio", ratio >= 3.0)
                    }
                }
            }
        }
    }

    @Test fun translationsAndTouchTargetsArePresent() {
        val names = listOf("settings_folder_color_title", "folder_color_default", "folder_color_description") +
            FolderColor.entries.map { "folder_color_${it.value}" }
        for (locale in listOf("values", "values-de", "values-zh-rCN", "values-zh-rTW")) {
            val text = File("src/main/res/$locale/strings.xml").readText()
            names.forEach { assertTrue("$locale $it", text.contains("name=\"$it\"")) }
        }
        assertTrue(File("src/main/res/values/dimens_phi.xml").readText().contains("name=\"phi_55\">55dp"))
    }

    companion object {
        fun contrast(a: Int, b: Int): Double {
            fun luminance(color: Int): Double {
                fun linear(shift: Int): Double {
                    val srgb = ((color shr shift) and 255) / 255.0
                    return if (srgb <= 0.04045) srgb / 12.92 else Math.pow((srgb + 0.055) / 1.055, 2.4)
                }
                return 0.2126 * linear(16) + 0.7152 * linear(8) + 0.0722 * linear(0)
            }
            val aL = luminance(a)
            val bL = luminance(b)
            return (maxOf(aL, bL) + 0.05) / (minOf(aL, bL) + 0.05)
        }
    }
}
