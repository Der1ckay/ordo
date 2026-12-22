/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.settings

import me.zhanghai.android.files.file.FolderColor

/** A prune that sees a file operation still in progress must be run again; the pending parent stays queued. */
internal enum class PruneWake { Defer, Skip, Apply }

/**
 * [activeOperations] is the count after the directory listing, not before it.
 * An empty listing is a real listing; only a missing one (`null`) or a volume that is not mounted is [PruneWake.Skip].
 * [PruneWake.Defer] keeps the pending parent so the same check is scheduled again.
 */
internal fun pruneWake(activeOperations: Int, children: Array<out String>?, mounted: Boolean): PruneWake = when {
    activeOperations != 0 -> PruneWake.Defer
    !mounted || children == null -> PruneWake.Skip
    else -> PruneWake.Apply
}

/** In insertion order: changing a colour makes that entry the newest. No inheritance. */
internal class FolderColorMap(private val limit: Int = 500) {
    private val colors = linkedMapOf<String, String>()
    companion object {
        fun normalizePath(path: String, externalRoot: String): String {
            val trimmed = path.trimEnd('/').ifEmpty { "/" }
            for (alias in listOf("/sdcard", "/storage/self/primary")) {
                if (trimmed == alias || trimmed.startsWith("$alias/")) return externalRoot + trimmed.removePrefix(alias)
            }
            return trimmed
        }

        /** A missing entry directly under these roots is an ejected volume, not a deleted folder. */
        fun retainsAbsentVolumeChildren(parent: String): Boolean {
            val root = parent.trimEnd('/').ifEmpty { "/" }
            return root == "/storage" || root == "/mnt/media_rw"
        }
    }

    fun snapshot(): Map<String, String> = LinkedHashMap(colors)

    fun set(path: String, color: String?) {
        colors.remove(path)
        if (path.startsWith('/') && color != null && FolderColor.fromValue(color) != FolderColor.THEME) {
            colors[path] = color
        }
        while (colors.size > limit) colors.remove(colors.keys.first())
    }

    fun move(source: String, target: String, descendants: Boolean = true) {
        if (source == target) return
        val moved = colors.filterKeys { it == source || descendants && it.startsWith("$source/") }
        if (descendants) delete(target)
        moved.keys.forEach(colors::remove)
        moved.forEach { (path, color) -> set(target + path.removePrefix(source), color) }
    }

    /**
     * The source directory is gone. A directory this job created takes the source's own colour.
     * A merge into a directory that already existed only drops the source, so the survivor keeps its colour.
     */
    fun finishDirectoryMove(source: String, target: String, targetCreated: Boolean) {
        if (targetCreated) move(source, target, descendants = false) else delete(source)
    }

    fun delete(path: String) {
        colors.keys.removeAll { it == path || it.startsWith("$path/") }
    }

    fun prune(parent: String, exists: (String) -> Boolean) {
        if (retainsAbsentVolumeChildren(parent)) return
        val prefix = parent.trimEnd('/') + "/"
        colors.keys.filter { it.startsWith(prefix) }.map { prefix + it.removePrefix(prefix).substringBefore('/') }
            .distinct().filterNot(exists).forEach(::delete)
    }
}
