/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.extract

import android.content.Intent
import java.io.File
import java.io.IOException
import me.zhanghai.android.files.trash.Trash
import me.zhanghai.android.files.util.asFileName

/** What an "Extract" intent from another app is allowed to open. */
internal enum class ExtractKind { FILE, CONTENT, REJECT }

internal object ExtractOpen {
    fun kind(scheme: String?): ExtractKind = when (scheme) {
        "file" -> ExtractKind.FILE
        "content" -> ExtractKind.CONTENT
        else -> ExtractKind.REJECT
    }

    /** The system lets a caller attach the read grant only for a URI it may grant itself. */
    fun contentGranted(intentFlags: Int): Boolean =
        intentFlags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0

    /**
     * Shared storage only. [Trash.rootOf] is null for app-private paths, `Android/data|obb|media`
     * (any case) and the trash. A raw path is not enough: `..` still matches the storage prefix.
     */
    fun allowsSharedFile(canonicalPath: String): Boolean = Trash.rootOf(canonicalPath) != null

    fun acceptedCanonical(canonicalPath: String, isFile: Boolean): String? =
        canonicalPath.takeIf { isFile && allowsSharedFile(canonicalPath) }

    /**
     * Collapses `.` and `..`. [Trash.rootOf] matches the raw text, so
     * `/storage/emulated/0/Download/../../data/secret.zip` would look shared until this runs.
     * Null when the path is empty or `..` climbs above the root.
     */
    fun collapseDots(path: String?): String? {
        if (path.isNullOrEmpty() || !path.startsWith('/')) return null
        val parts = ArrayDeque<String>()
        for (part in path.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (parts.isEmpty()) return null else parts.removeAt(parts.lastIndex)
                else -> parts.addLast(part)
            }
        }
        if (parts.isEmpty()) return null
        return "/" + parts.joinToString("/")
    }

    fun acceptedFile(path: String?): String? {
        val collapsed = collapseDots(path) ?: return null
        val file = try {
            File(collapsed).canonicalFile
        } catch (e: IOException) {
            return null
        }
        return acceptedCanonical(file.path, file.isFile)
    }

    /** Shown in the folder picker. Never a path. */
    fun displayName(raw: String?): String {
        val cleaned = raw.orEmpty()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .filter { it >= ' ' && it != '\u007f' }
        return cleaned.takeUnless { it.isBlank() || it == "." || it == ".." } ?: "archive"
    }

    fun cacheFileName(raw: String): String {
        val name = displayName(raw)
        if (name.toByteArray(Charsets.UTF_8).size <= 255) return name
        val extension = name.asFileName().extensions.let { if (it.isEmpty()) "" else ".$it" }
        val extensionBytes = extension.toByteArray(Charsets.UTF_8).size
        require(extensionBytes < 255)
        val base = utf8Prefix(name.removeSuffix(extension), 255 - extensionBytes)
        require(base.isNotEmpty())
        return base + extension
    }

    private fun utf8Prefix(value: String, limit: Int): String {
        var end = 0
        var bytes = 0
        while (end < value.length) {
            val next = end + Character.charCount(Character.codePointAt(value, end))
            val size = value.substring(end, next).toByteArray(Charsets.UTF_8).size
            if (bytes + size > limit) break
            bytes += size
            end = next
        }
        return value.substring(0, end)
    }
}
