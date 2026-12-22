/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    private fun row(
        title: String?,
        summary: String? = null,
        key: String? = null,
        visible: Boolean = true
    ) = SettingsSearchNode(false, visible, key, title, listOfNotNull(summary), emptyList())

    private fun group(vararg children: SettingsSearchNode, visible: Boolean = true, title: String? = null) =
        SettingsSearchNode(true, visible, null, title, emptyList(), children.toList())

    private fun entry(
        title: String?,
        summary: String? = null,
        key: String? = null,
        section: String? = "a",
        group: String? = null
    ) = SettingsSearchEntry(section, key, title, listOfNotNull(summary), group)

    private fun titles(entries: List<SettingsSearchEntry>) = entries.map { it.title }

    @Test
    fun hiddenRowsAndRowsOfHiddenGroupsAreNotIndexed() {
        val screen = group(
            row("Shown"),
            row("Hidden", visible = false),
            group(row("In hidden group"), visible = false),
            group(row("Nested"))
        )
        assertEquals(listOf("Shown", "Nested"), titles(SettingsSearch.entries("a", screen)))
    }

    @Test
    fun groupsAndRowsWithoutTextAreNotEntries() {
        val screen = group(row(null), row(null, summary = "Only a summary"), group())
        val entries = SettingsSearch.entries("a", screen)
        assertEquals(1, entries.size)
        assertEquals("Only a summary", entries.single().target)
    }

    @Test
    fun matchingIgnoresCaseAndAccents() {
        val entries = listOf(entry("Dunkelmodus für Menüs"), entry("Résumé playback"), entry("Other"))
        assertEquals(listOf("Dunkelmodus für Menüs"), titles(SettingsSearch.search(entries, "MENUS")))
        assertEquals(listOf("Dunkelmodus für Menüs"), titles(SettingsSearch.search(entries, "menü")))
        assertEquals(listOf("Résumé playback"), titles(SettingsSearch.search(entries, "resume")))
    }

    @Test
    fun summaryMatchesAndTitleHitsComeFirst() {
        val entries = listOf(
            entry("Trash", summary = "Keeps deleted files, colour of the bin"),
            entry("Accent colour"),
            entry("Language")
        )
        assertEquals(listOf("Accent colour", "Trash"), titles(SettingsSearch.search(entries, "colour")))
    }

    @Test
    fun everyWordHasToMatchAndABlankQueryFindsNothing() {
        val entries = listOf(entry("Night mode", summary = "Dark at night"), entry("Black night mode"))
        assertEquals(listOf("Black night mode"), titles(SettingsSearch.search(entries, " night  black ")))
        assertEquals(listOf("Night mode"), titles(SettingsSearch.search(entries, "mode dark")))
        assertTrue(SettingsSearch.search(entries, "   ").isEmpty())
        assertTrue(SettingsSearch.search(entries, "missing").isEmpty())
    }

    @Test
    fun aSettingOnTwoPagesIsListedOnceForTheFirstPage() {
        val entries = listOf(
            entry("Night mode", key = "night", section = "music"),
            entry("Night mode", key = "night", section = "appearance"),
            entry("Storage", section = "storage"),
            entry("Storage", section = "other")
        )
        assertEquals(listOf("music", "storage", "other"), SettingsSearch.distinct(entries).map { it.section })
    }

    // Rows a page builds in code reach the index as nodes too: the icon colour row of each app under its heading.
    @Test
    fun rowsCarryTheHeadingTheyStandUnderAndAreFoundByIt() {
        val screen = group(
            row("Ordo Music", key = "launcher_music"),
            group(row("Ordo", key = "launcher_color_home"), row("Ordo Music", key = "launcher_color_music"),
                title = "Icon colours")
        )
        val entries = SettingsSearch.entries("launcher_icons", screen)
        assertEquals(listOf(null, "Icon colours", "Icon colours"), entries.map { it.group })
        assertEquals(
            listOf("launcher_color_home", "launcher_color_music"),
            SettingsSearch.search(entries, "icon colours").map { it.key }
        )
        assertEquals(
            listOf("launcher_music", "launcher_color_music"), SettingsSearch.search(entries, "music").map { it.key }
        )
        assertEquals(listOf("launcher_color_music"), SettingsSearch.search(entries, "colours music").map { it.key })
    }

    @Test
    fun aHeadingInsideAHeadingWinsAndAnUntitledGroupKeepsTheOuterOne() {
        val screen = group(group(row("Deep"), title = null), row("Flat"), title = "Outer")
        assertEquals(listOf("Outer", "Outer"), SettingsSearch.entries("a", screen).map { it.group })
    }

    @Test
    fun aRowFoundOnlyByItsHeadingComesAfterTitleHits() {
        val entries = listOf(entry("Seek", group = "Gestures"), entry("Gestures help"))
        assertEquals(listOf("Gestures help", "Seek"), titles(SettingsSearch.search(entries, "gestures")))
    }

    // The standard folders reach the index with their title only: their path (/storage/…/Download) is no search text.
    @Test
    fun aRowWithoutSummaryIsFoundByItsTitleOnly() {
        val entries = SettingsSearch.entries("standard_directories", group(row("Downloads", key = "Download")))
        assertEquals(listOf("Download"), SettingsSearch.search(entries, "downloads").map { it.target })
        assertTrue(SettingsSearch.search(entries, "storage").isEmpty())
        assertTrue(entries.single().summaries.isEmpty())
    }

    @Test
    fun targetIsTheKeyThenTheTitle() {
        assertEquals("night", entry("Night mode", key = "night").target)
        assertEquals("Storage", entry("Storage", summary = "None").target)
    }
}
