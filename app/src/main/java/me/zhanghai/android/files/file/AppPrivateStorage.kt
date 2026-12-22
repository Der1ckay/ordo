/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.file

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.StrictMode
import java.io.File
import java8.nio.file.Path
import me.zhanghai.android.files.BuildConfig
import me.zhanghai.android.files.provider.archive.archiveFile
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.provider.content.isContentPath
import me.zhanghai.android.files.provider.document.documentTreeUri
import me.zhanghai.android.files.provider.document.isDocumentPath
import me.zhanghai.android.files.trash.Trash
import me.zhanghai.android.files.viewer.image.canonicalizeAbsolutePath
import me.zhanghai.android.files.viewer.image.normalizeAbsolutePath
import me.zhanghai.android.files.viewer.image.stripProcRoot
import me.zhanghai.android.files.viewer.image.externalImageUriRejected

/** Where Ordo keeps what belongs to Ordo alone, and the few files in it that Ordo hands to other apps. */
internal object AppPrivateStorage {
    // Made by Ordo to give to another app (open with, share); see FileJobs, VideoPicture and EditedShareViewModel.
    const val OPEN_CACHE_DIRECTORY = "open_cache"
    const val SHARED_CSV_FILE = "ordo-messwerte.csv"
    const val SHARED_EDITS_DIRECTORY = "shared-edits"

    /** [canonicalPath] already has `..` and symlinks resolved. */
    fun isPrivate(
        canonicalPath: String,
        dataRoots: List<String>,
        packageNames: List<String>,
        shareable: List<String>
    ): Boolean {
        if (isSystemPath(canonicalPath)) return true
        val inside = dataRoots.any { isInside(canonicalPath, it) } ||
            isExternalAppSpecific(canonicalPath, packageNames)
        return inside && shareable.none { isInside(canonicalPath, it) }
    }

    /** Process memory, environment and descriptors (`/proc`), kernel and device nodes: never for another app. */
    fun isSystemPath(path: String): Boolean = SYSTEM_ROOTS.any { isInside(path, it) }

    private val SYSTEM_ROOTS = listOf("/proc", "/sys", "/dev", "/data_mirror")

    /**
     * Whether [path] (a name on the local disk, as the system opens it) lies in private storage or in a system
     * directory. It looks at the name as written and at the name the kernel resolves it to, so `..`, symlinks and
     * `/proc/self` cannot hide it. A name the check cannot resolve exactly counts as private: U+FFFD means a byte
     * that is no UTF-8 was replaced, so the file the check sees may not be the file that is opened.
     */
    fun isPrivatePath(
        path: String,
        dataRoots: List<String>,
        packageNames: List<String>,
        shareable: List<String>
    ): Boolean {
        if ('\uFFFD' in path) return true
        if (isSystemPath(stripProcRoot(normalizeAbsolutePath(path)))) return true
        val resolved = try {
            File(path).canonicalPath
        } catch (e: Exception) {
            return true
        }
        if ('\uFFFD' in resolved) return true
        return isPrivate(
            canonicalizeAbsolutePath(resolved), canonicalRoots(dataRoots), packageNames, canonicalRoots(shareable)
        )
    }

    /** Each root as written and with its symlinks resolved: the checked path is always resolved. */
    fun canonicalRoots(roots: List<String>): List<String> =
        roots.flatMap { listOf(normalizeAbsolutePath(it), canonicalizeAbsolutePath(it)) }.distinct()

    fun isInside(path: String, directory: String): Boolean {
        val base = directory.trimEnd('/')
        return path == base || path.startsWith("$base/")
    }

    /** `…/Android/data|obb|media/<package>` on any volume. */
    fun isExternalAppSpecific(path: String, packageNames: List<String>): Boolean {
        val segments = path.split('/')
        for (index in 0 until segments.size - 2) {
            if (segments[index].equals("Android", ignoreCase = true) &&
                segments[index + 1].lowercase() in EXTERNAL_KINDS &&
                packageNames.any { segments[index + 2].equals(it, ignoreCase = true) }
            ) {
                return true
            }
        }
        return false
    }

    private val EXTERNAL_KINDS = setOf("data", "obb", "media")

    /** The trash folder, or any `Android/data|obb|media` folder: not for a start folder another app names. */
    fun isTrashOrAppSpecific(path: String): Boolean {
        val segments = path.split('/')
        return segments.any { it.equals(Trash.DIRECTORY_NAME, ignoreCase = true) } ||
            segments.dropLast(1).withIndex().any { (index, segment) ->
                segment.equals("Android", ignoreCase = true) && segments[index + 1].lowercase() in EXTERNAL_KINDS
            }
    }

    /** Paths from ApplicationInfo only: the Context accessors may create directories. */
    fun dataRoots(context: Context): List<String> {
        val info = context.applicationInfo
        val name = context.packageName
        // deviceProtectedDataDir exists from API 24 only.
        val deviceProtected = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) info.deviceProtectedDataDir else null
        return listOfNotNull(info.dataDir, deviceProtected, "/data/data/$name", "/data/user/0/$name").distinct()
    }

    /** Whether [path] resolves (symlinks included) to a name inside [openCache]; false when it cannot be resolved. */
    fun isInsideOpenCache(path: String, openCache: String): Boolean {
        if ('\uFFFD' in path) return false
        val resolved = try {
            File(path).canonicalPath
        } catch (e: Exception) {
            return false
        }
        if ('\uFFFD' in resolved) return false
        val name = canonicalizeAbsolutePath(resolved)
        return canonicalRoots(listOf(openCache)).any { isInside(name, it) }
    }

    /**
     * A request path of Ordo's file provider ([fileProviderUri]) that Save as may copy with Ordo's access: a plain
     * local file outside private storage, or one inside `open_cache`. Never a remote server, never a private file.
     */
    fun ownShareAccepted(
        uriPath: String?,
        openCache: String,
        dataRoots: List<String>,
        packageNames: List<String>
    ): Boolean {
        val path = FileProviderConfinement.embeddedLocalUri(uriPath)?.path ?: return false
        return isInsideOpenCache(path, openCache) || !isPrivatePath(path, dataRoots, packageNames, emptyList())
    }

    fun openCache(context: Context): String =
        File(File(context.applicationInfo.dataDir, "cache"), OPEN_CACHE_DIRECTORY).path

    fun shareable(context: Context): List<String> {
        val cache = File(context.applicationInfo.dataDir, "cache")
        return listOf(File(cache, OPEN_CACHE_DIRECTORY).path, File(cache, SHARED_CSV_FILE).path,
            File(cache, SHARED_EDITS_DIRECTORY).path)
    }
}

/**
 * Whether [path] lies in Ordo's own private storage (or `/proc`, `/sys`, `/dev`), after `..` and symlinks are
 * resolved. [allowShared] lets the files Ordo makes for other apps through; the provider needs that, a path from an
 * intent never does. Archives count by the archive file; remote and document paths are not on this disk.
 */
internal fun Context.isAppPrivatePath(path: Path, allowShared: Boolean = false): Boolean {
    if (path.isArchivePath) return isAppPrivatePath(path.archiveFile, allowShared)
    if (!path.isLinuxPath) return false
    return isAppPrivateFile(path.toString(), allowShared)
}

/** [isAppPrivatePath] for a name on the local disk, e.g. the target of a descriptor. */
internal fun Context.isAppPrivateFile(path: String, allowShared: Boolean = false): Boolean {
    // A few lstat calls; this also runs on the main thread, where the debug build would log them.
    val oldPolicy = StrictMode.allowThreadDiskReads()
    try {
        return AppPrivateStorage.isPrivatePath(
            path,
            AppPrivateStorage.dataRoots(this),
            listOf(packageName, BuildConfig.APPLICATION_ID).distinct(),
            if (allowShared) AppPrivateStorage.shareable(this) else emptyList()
        )
    } finally {
        StrictMode.setThreadPolicy(oldPolicy)
    }
}

/**
 * Own providers read with Ordo's access, so a URI another app names must not point at one, except the file
 * provider for a path that is not private (Ordo's own "open with" hands those out). [ownAuthorities] are the
 * authorities Ordo's providers have in the manifest (null: not known, so every authority is refused).
 */
internal fun ownContentAuthorityRejected(
    authority: String?,
    ownAuthorities: Collection<String>?,
    fileProviderAuthority: String
): Boolean {
    if (authority.isNullOrEmpty()) return false
    if (ownAuthorities == null) return true
    // "userId@authority" names the same provider.
    val host = authority.substringAfterLast('@')
    val own = ownAuthorities.any { host.equals(it, ignoreCase = true) }
    return own && !(host == authority && host.equals(fileProviderAuthority, ignoreCase = true))
}

/** The authorities of all providers Ordo declares, from the package manager; null when it cannot say. */
internal fun Context.ownProviderAuthorities(): List<String>? = try {
    @Suppress("DEPRECATION")
    packageManager.getPackageInfo(packageName, PackageManager.GET_PROVIDERS).providers
        ?.flatMap { it.authority?.split(';').orEmpty() }
        ?.filter { it.isNotEmpty() }
} catch (e: Exception) {
    null
}

/**
 * [uri] is from an intent of another app. Ordo opens it with its own identity, so it is refused when it is a private
 * file or one of Ordo's own providers. Ordo's file provider is refused as well, unless [allowOpenCache]: then only
 * for a plain local file inside `open_cache` (the archive Ordo itself handed to the extract entry; no saved
 * server, no other file). [allowOwnShare] (Save as) takes the file provider by [AppPrivateStorage.ownShareAccepted]:
 * the system grant-checked the URI, so the sender holds Ordo's own grant of it; the target check covers Android
 * versions that skip that check when the receiver owns the provider.
 */
internal fun Context.appPrivateUriRejected(
    uri: String?,
    allowOpenCache: Boolean = false,
    allowOwnShare: Boolean = false
): Boolean {
    val names = listOf(packageName, BuildConfig.APPLICATION_ID).distinct()
    val roots = AppPrivateStorage.dataRoots(this)
    val parsed = uri?.let(Uri::parse)
    val authority = parsed?.takeIf { it.scheme.equals("content", ignoreCase = true) }?.authority
    // Before externalImageUriRejected, which refuses all of the data directory and so open_cache too.
    if (allowOwnShare && authority.equals(BuildConfig.FILE_PROVIDIER_AUTHORITY, ignoreCase = true)) {
        return uri !in HandedOutUris ||
            !AppPrivateStorage.ownShareAccepted(parsed?.path, AppPrivateStorage.openCache(this), roots, names)
    }
    return externalImageUriRejected(uri, roots, names) ||
        ownContentAuthorityRejected(authority, ownProviderAuthorities(), BuildConfig.FILE_PROVIDIER_AUTHORITY) ||
        (authority != null && authority.equals(BuildConfig.FILE_PROVIDIER_AUTHORITY, ignoreCase = true) &&
            (!allowOpenCache || fileProviderTargetRejected(parsed?.path)))
}

private fun Context.fileProviderTargetRejected(uriPath: String?): Boolean {
    val embedded = FileProviderConfinement.embeddedLocalUri(uriPath) ?: return true
    val path = try {
        java8.nio.file.Paths.get(embedded)
    } catch (e: RuntimeException) {
        return true
    }
    return !path.isLinuxPath || !AppPrivateStorage.isInsideOpenCache(path.toString(), AppPrivateStorage.openCache(this))
}

/**
 * A start folder from another app's intent: the local disk outside private storage, the trash and other apps'
 * `Android/data|obb|media`, or a document of another app.
 * Not a saved server (smb, sftp, ftp, webdav), not Ordo's own providers.
 */
internal fun Context.foreignStartPathRejected(path: Path): Boolean {
    val base = if (path.isArchivePath) path.archiveFile else path
    if (base.isLinuxPath) {
        val name = base.toString()
        val oldPolicy = StrictMode.allowThreadDiskReads()
        val resolved = try {
            File(name).canonicalPath
        } catch (e: Exception) {
            return true
        } finally {
            StrictMode.setThreadPolicy(oldPolicy)
        }
        return isAppPrivatePath(base) || AppPrivateStorage.isTrashOrAppSpecific(normalizeAbsolutePath(name)) ||
            AppPrivateStorage.isTrashOrAppSpecific(resolved)
    }
    val authority = try {
        when {
            base.isContentPath -> base.toUri().authority
            base.isDocumentPath -> base.documentTreeUri.authority
            else -> return true
        }
    } catch (e: Exception) {
        return true
    }
    // No exception for the file provider: it is never a folder.
    return authority.isNullOrEmpty() || ownContentAuthorityRejected(authority, ownProviderAuthorities(), "")
}
