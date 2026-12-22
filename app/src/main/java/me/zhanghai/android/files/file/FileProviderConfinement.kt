/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.file

import java.io.ByteArrayOutputStream
import java.net.URI

/**
 * What [FileProvider] accepts as a request path. Ordo builds exactly one form (see [fileProviderUri]):
 * a single path segment that holds an encoded `file:` (or remote) URI. Everything else is refused, so the
 * path that is checked is the path that is opened.
 */
internal object FileProviderConfinement {
    // Remote file systems that Ordo itself can share through the provider; they never touch the local disk.
    private val REMOTE_SCHEMES = setOf("smb", "sftp", "ftp", "ftps", "ftpes", "dav", "davs")

    /**
     * [uriPath] is `Uri.getPath()` of the request (decoded once). Returns the embedded URI, or null when the
     * request is not exactly what [fileProviderUri] creates.
     */
    fun embeddedUri(uriPath: String?): URI? {
        if (uriPath == null || uriPath.length < 2 || uriPath[0] != '/') return null
        val segment = uriPath.substring(1)
        if ('/' in segment) return null
        val decoded = percentDecode(segment) ?: return null
        if (REPLACEMENT in decoded) return null
        val uri = try {
            URI(decoded)
        } catch (e: Exception) {
            return null
        }
        val scheme = uri.scheme?.lowercase() ?: return null
        if (uri.isOpaque) return null
        if (uri.rawFragment != null) return null
        if (scheme == "file") {
            if (!uri.rawAuthority.isNullOrEmpty() || uri.rawQuery != null) return null
        } else if (scheme in REMOTE_SCHEMES) {
            if (!remoteQueryAccepted(scheme, uri.rawQuery)) return null
        } else {
            return null
        }
        val rawPath = uri.rawPath
        val path = uri.path
        if (rawPath.isNullOrEmpty() || path.isNullOrEmpty() || !path.startsWith("/")) return null
        // An encoded slash or a NUL would split or end a name after the checks below.
        if (rawPath.contains("%2f", ignoreCase = true) || '\u0000' in path) return null
        // A byte that is no UTF-8 (%FF) became U+FFFD in the String, but a path keeps the byte: the name that is
        // checked would then not be the name that is opened.
        if (REPLACEMENT in path || REPLACEMENT in rawPath) return null
        // A remote server may take a backslash as a separator, so "..\\x" would pass the dot-segment check below.
        if (scheme != "file" && ('\\' in path || rawPath.contains("%5c", ignoreCase = true))) return null
        if (hasDotSegment(rawPath) || hasDotSegment(path)) return null
        return uri
    }

    // Only FtpPath.toUri puts a query on a URI (the server's mode and encoding); no other scheme has one.
    private fun remoteQueryAccepted(scheme: String, rawQuery: String?): Boolean {
        if (rawQuery == null) return true
        if (scheme !in FTP_SCHEMES) return false
        return rawQuery.split('&').all { pair ->
            pair.substringBefore('=') in FTP_QUERY_KEYS && '\\' !in pair && !pair.contains("%5c", ignoreCase = true)
        }
    }

    private val FTP_SCHEMES = setOf("ftp", "ftps", "ftpes")
    private val FTP_QUERY_KEYS = setOf("mode", "encoding")

    /** Like [embeddedUri], for a caller that must only reach a plain local file. */
    fun embeddedLocalUri(uriPath: String?): URI? =
        embeddedUri(uriPath)?.takeIf { it.scheme.equals("file", ignoreCase = true) }

    private const val REPLACEMENT = '\uFFFD'

    private fun hasDotSegment(path: String): Boolean =
        path.split('/').any { it == "." || it == ".." }

    private fun percentDecode(value: String): String? {
        val bytes = ByteArrayOutputStream(value.length)
        var index = 0
        while (index < value.length) {
            val char = value[index]
            if (char == '%') {
                if (index + 2 >= value.length) return null
                val high = Character.digit(value[index + 1], 16)
                val low = Character.digit(value[index + 2], 16)
                if (high < 0 || low < 0) return null
                bytes.write(high * 16 + low)
                index += 3
            } else {
                val codePoint = value.codePointAt(index)
                val length = Character.charCount(codePoint)
                bytes.write(value.substring(index, index + length).toByteArray(Charsets.UTF_8))
                index += length
            }
        }
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }
}
