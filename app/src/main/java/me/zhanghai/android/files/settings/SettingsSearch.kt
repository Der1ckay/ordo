/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.animation.ObjectAnimator
import android.content.Context
import android.content.res.Resources
import android.content.res.XmlResourceParser
import android.graphics.drawable.GradientDrawable
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.animation.doOnEnd
import androidx.core.view.doOnNextLayout
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.Normalizer
import java.util.Locale
import me.zhanghai.android.files.R
import me.zhanghai.android.files.ui.Motion
import me.zhanghai.android.files.util.getColorByAttr
import org.xmlpull.v1.XmlPullParser

/** One element of a preference XML, with its texts resolved for this device and language. */
class SettingsSearchNode(
    val isGroup: Boolean,
    val isVisible: Boolean,
    val key: String?,
    val title: String?,
    val summaries: List<String>,
    val children: List<SettingsSearchNode>
)

/**
 * A setting the search can find. [section] is the page that holds it, null for the overview; [group] the heading it
 * stands under on that page, if any.
 */
data class SettingsSearchEntry(
    val section: String?,
    val key: String?,
    val title: String?,
    val summaries: List<String>,
    val group: String? = null
) {
    /** How the page finds the row again: by key, and for rows without one by their text. */
    val target: String
        get() = key ?: title ?: summaries.first()
}

/**
 * Search over all settings pages. The index is read from the pages' own preference XML ([SettingsActivity.xmlRes]),
 * so a new setting or page is found without touching this file. The rows two pages build in code come from the
 * pages themselves, out of what they build their rows from ([LauncherIconsPreferenceFragment.searchNodes],
 * [StandardDirectoryListPreferenceFragment.searchNodes]).
 * shortcut: summaries a page fills in code (the chosen colour, a path, a state) are not in the index, only the
 * texts of the XML; index the inflated pages instead if those have to be found.
 */
object SettingsSearch {
    /** The settings of one page: rows with a text, without anything hidden on this device. */
    fun entries(section: String?, node: SettingsSearchNode, group: String? = null): List<SettingsSearchEntry> =
        when {
            !node.isVisible -> emptyList()
            node.isGroup -> node.children.flatMap { entries(section, it, node.title ?: group) }
            node.title == null && node.summaries.isEmpty() -> emptyList()
            else -> listOf(SettingsSearchEntry(section, node.key, node.title, node.summaries, group))
        }

    /** A setting shown on several pages (same key) is listed once, for the page that comes first. */
    fun distinct(entries: List<SettingsSearchEntry>): List<SettingsSearchEntry> = entries.distinctBy { it.key ?: it }

    /**
     * Every word of [query] has to occur in the title, a summary or the heading the setting stands under (so
     * "icon colours" finds the row of each app); hits in the title come first.
     */
    fun search(entries: List<SettingsSearchEntry>, query: String): List<SettingsSearchEntry> {
        val words = normalize(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        return entries
            .mapNotNull { entry ->
                val title = normalize(entry.title.orEmpty())
                val text = title + "\n" + normalize((entry.summaries + entry.group.orEmpty()).joinToString("\n"))
                if (words.all { it in text }) entry to words.all { it in title } else null
            }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    /** Lower case and without accents, so "farbe" finds "Farbe" and "resume" finds "Résumé". */
    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase(Locale.ROOT)

    /** All pages, [current] first so that a setting it shares with another page is found on this one. */
    fun index(context: Context, current: String?): List<SettingsSearchEntry> {
        val sections = listOf(current) + (listOf(null) + SettingsActivity.SEARCH_PAGES - current)
        return distinct(sections.flatMap { section -> nodes(context, section).flatMap { entries(section, it) } })
    }

    private fun nodes(context: Context, section: String?): List<SettingsSearchNode> =
        when (section) {
            SettingsActivity.PAGE_STANDARD_DIRECTORIES -> StandardDirectoryListPreferenceFragment.searchNodes(context)
            SettingsActivity.SECTION_LAUNCHER_ICONS ->
                xmlNodes(context, section) + LauncherIconsPreferenceFragment.searchNodes(context)
            else -> xmlNodes(context, section)
        }

    private fun xmlNodes(context: Context, section: String?): List<SettingsSearchNode> =
        context.resources.getXml(SettingsActivity.xmlRes(section)).use { parser ->
            var event = parser.eventType
            while (event != XmlPullParser.START_TAG && event != XmlPullParser.END_DOCUMENT) {
                event = parser.next()
            }
            if (event == XmlPullParser.START_TAG) listOf(parser.readNode(context.resources)) else emptyList()
        }

    private fun XmlResourceParser.readNode(resources: Resources): SettingsSearchNode {
        // The attributes belong to the current tag, so they are read before the children.
        val isGroup = name == "PreferenceScreen" || name == "PreferenceCategory"
        val visibleId = getAttributeResourceValue(APP, "isPreferenceVisible", 0)
        val isVisible = if (visibleId != 0) {
            resources.getBoolean(visibleId)
        } else {
            getAttributeBooleanValue(APP, "isPreferenceVisible", true)
        }
        val key = text(resources, "key")
        val title = text(resources, "title")
        val summaries = listOfNotNull(
            text(resources, "summary"), text(resources, "summaryOn"), text(resources, "summaryOff")
        )
        val children = mutableListOf<SettingsSearchNode>()
        while (true) {
            when (next()) {
                XmlPullParser.START_TAG -> children += readNode(resources)
                XmlPullParser.END_TAG, XmlPullParser.END_DOCUMENT -> break
            }
        }
        return SettingsSearchNode(isGroup, isVisible, key, title, summaries, children)
    }

    private fun XmlResourceParser.text(resources: Resources, name: String): String? {
        for (namespace in arrayOf(ANDROID, APP)) {
            val id = getAttributeResourceValue(namespace, name, 0)
            if (id != 0) return resources.getString(id).ifBlank { null }
            getAttributeValue(namespace, name)?.let { return it.ifBlank { null } }
        }
        return null
    }

    private const val ANDROID = "http://schemas.android.com/apk/res/android"
    private const val APP = "http://schemas.android.com/apk/res-auto"
}

/**
 * Scrolls to the row of a search hit ([SettingsSearchEntry.target]) and marks it for a moment. The row is looked up
 * in the page as it is now, so a hit for a row this page does not show does nothing.
 */
fun PreferenceFragmentCompat.highlightPreference(target: String) {
    val preference = preferenceScreen?.findTarget(target) ?: return
    val listView = listView ?: return
    val position = (listView.adapter as? PreferenceGroup.PreferencePositionCallback)
        ?.getPreferenceAdapterPosition(preference) ?: return
    if (position == RecyclerView.NO_POSITION) return
    // A third down the page, so the rows before it give it context.
    (listView.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(position, listView.height / 3)
    listView.doOnNextLayout {
        val row = listView.findViewHolderForAdapterPosition(position)?.itemView ?: return@doOnNextLayout
        val resources = row.resources
        val insetH = resources.getDimensionPixelSize(R.dimen.phi_8)
        val insetV = resources.getDimensionPixelSize(R.dimen.phi_3)
        // The shape and colour of the rows' touch feedback (ordo_row_ripple), drawn over the row whatever its layout.
        val mark = GradientDrawable().apply {
            cornerRadius = resources.getDimension(R.dimen.phi_radius_l)
            setColor(row.context.getColorByAttr(androidx.appcompat.R.attr.colorControlHighlight))
            setBounds(insetH, insetV, row.width - insetH, row.height - insetV)
        }
        row.overlay.add(mark)
        if (Motion.any) {
            ObjectAnimator.ofInt(mark, "alpha", 0, 255, 255, 255, 0).apply {
                duration = HIGHLIGHT_DURATION_MS
                doOnEnd { row.overlay.remove(mark) }
                start()
            }
        } else {
            row.postDelayed({ row.overlay.remove(mark) }, HIGHLIGHT_DURATION_MS)
        }
        // TalkBack reads the row the search led to.
        row.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
    }
}

private fun PreferenceGroup.findTarget(target: String): Preference? {
    for (i in 0 until preferenceCount) {
        val preference = getPreference(i)
        if (preference is PreferenceGroup) {
            if (preference.isVisible) preference.findTarget(target)?.let { return it }
        } else if (preference.isVisible &&
            (preference.key ?: preference.title?.toString() ?: preference.summary?.toString()) == target) {
            return preference
        }
    }
    return null
}

private const val HIGHLIGHT_DURATION_MS = 1500L
