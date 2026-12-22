/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.text

import java.net.URI
import java.net.URLDecoder

internal data class ExternalTextEditorTarget(
    val uri: String,
    val canonicalPath: String?,
    val writable: Boolean
)

/**
 * Returns the exact foreign content URI (the system lets a caller attach the read grant only for a URI it may
 * grant), or a canonical shared-storage file URI outside the trash, read-only. Everything else
 * fails closed. [canonicalize] is supplied by the Android boundary so this decision stays pure.
 */
internal fun allowExternalTextEditorTarget(
    value: String,
    storageRoots: List<String>,
    ownAuthorities: Set<String>,
    ownPackageNames: Set<String> = emptySet(),
    contentReadGranted: Boolean = false,
    contentWriteGranted: Boolean = false,
    // True for what the shared trash keeps out: the trash itself and other apps' Android/data|obb|media.
    isTrash: (String) -> Boolean,
    canonicalize: (String) -> String?
): ExternalTextEditorTarget? {
    val uri = try {
        URI(value)
    } catch (_: Exception) {
        return null
    }
    return when (uri.scheme) {
        "content" -> {
            if (!value.startsWith("content://") || uri.isOpaque) return null
            val authority = uri.rawAuthority ?: return null
            if (authority.isEmpty() || '%' in authority || ':' in authority ||
                authority.any(Char::isWhitespace)) return null
            val providerAuthority = authority.substringAfterLast('@')
            if (providerAuthority.isEmpty() || ownAuthorities.any {
                    providerAuthority.equals(it, ignoreCase = true)
                } || ownPackageNames.any {
                    providerAuthority.equals(it, ignoreCase = true) ||
                        providerAuthority.startsWith("$it.", ignoreCase = true)
                } || !contentReadGranted ||
                isProtectedExternalStorageDocument(uri)) {
                return null
            }
            ExternalTextEditorTarget(value, null, contentWriteGranted)
        }
        "file" -> {
            if (!value.startsWith("file://") || uri.isOpaque ||
                !uri.rawAuthority.isNullOrEmpty() || uri.rawQuery != null ||
                uri.rawFragment != null) {
                return null
            }
            val rawPath = uri.rawPath ?: return null
            val path = uri.path ?: return null
            if (!rawPath.startsWith('/') || !path.startsWith('/') ||
                '\u0000' in path || "//" in path || hasDotSegment(rawPath) ||
                hasDotSegment(path)) {
                return null
            }
            val canonicalPath = canonicalize(path) ?: return null
            if (!canonicalPath.startsWith('/') ||
                !isAllowedSharedStoragePath(canonicalPath, storageRoots) || isTrash(canonicalPath)) {
                return null
            }
            // A caller without storage access must not write what Ordo reaches with all-files access.
            ExternalTextEditorTarget(fileUri(canonicalPath), canonicalPath, false)
        }
        else -> null
    }
}

private fun hasDotSegment(path: String): Boolean =
    path.split('/').any { it == "." || it == ".." }

private fun isAllowedSharedStoragePath(path: String, storageRoots: List<String>): Boolean {
    if ('\u0000' in path || "//" in path) return false
    for (rootValue in storageRoots) {
        val root = rootValue.trimEnd('/')
        if (root.isEmpty()) continue
        if (!path.startsWith("$root/", ignoreCase = true)) continue
        val relative = path.substring(root.length + 1)
        val segments = relative.split('/')
        if (segments.size >= 2 && segments[0].equals("Android", ignoreCase = true) &&
            segments[1].lowercase() in setOf("data", "obb", "media")) {
            return false
        }
        return true
    }
    return false
}

private fun providerAuthority(uri: URI): String =
    uri.rawAuthority.orEmpty().substringAfterLast('@')

private fun isProtectedExternalStorageDocument(uri: URI): Boolean {
    if (!providerAuthority(uri).equals("com.android.externalstorage.documents", ignoreCase = true)) {
        return false
    }
    return listOf("document", "tree").mapNotNull { documentId(uri, it) }.any { documentId ->
        val segments = documentId.substringAfter(':', "").split('/')
        ".." in segments || segments.size >= 2 &&
            segments[0].equals("Android", ignoreCase = true) &&
            segments[1].lowercase() in setOf("data", "obb", "media")
    }
}

// Document IDs contain encoded slashes, so the raw path is split first and each segment decoded.
private fun documentId(uri: URI, marker: String): String? {
    val segments = uri.rawPath?.split('/') ?: return null
    val index = segments.indexOf(marker)
    val segment = segments.getOrNull(index + 1)?.takeIf { index >= 0 && it.isNotEmpty() }
        ?: return null
    return try {
        URLDecoder.decode(segment.replace("+", "%2B"), "UTF-8")
    } catch (_: Exception) {
        null
    }
}

internal fun fileUri(path: String): String = URI("file", "", path, null).toASCIIString()

/**
 * Percent-encodes what [java.net.URI] refuses in a raw (still encoded) path, query or fragment and leaves every
 * existing escape such as `%2F` as it is.
 */
internal fun encodeIllegalUriCharacters(raw: String): String {
    val result = StringBuilder(raw.length)
    var index = 0
    while (index < raw.length) {
        val char = raw[index]
        val isEscape = char == '%' && index + 2 < raw.length &&
            Character.digit(raw[index + 1], 16) >= 0 && Character.digit(raw[index + 2], 16) >= 0
        if (isEscape || char.code in 0x21..0x7E && char !in ILLEGAL_ASCII) {
            result.append(char)
            index++
        } else {
            val length = Character.charCount(raw.codePointAt(index))
            raw.substring(index, index + length).toByteArray(Charsets.UTF_8).forEach {
                result.append('%').append("%02X".format(it.toInt() and 0xFF))
            }
            index += length
        }
    }
    return result.toString()
}

private const val ILLEGAL_ASCII = "\"<>\\^`{|}[]%#"
