/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.file

import me.zhanghai.android.files.viewer.image.canonicalizeAbsolutePath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class AppPrivateStorageTest {
    @get:Rule val temp = TemporaryFolder()

    private val data = "/data/user/0/com.beko2210.ordo"
    private val names = listOf("com.beko2210.ordo")
    private val shareable = listOf("$data/cache/open_cache", "$data/cache/ordo-messwerte.csv")

    private fun isPrivate(path: String) = AppPrivateStorage.isPrivate(path, listOf(data), names, shareable)

    @Test fun ordosDataDirectoriesArePrivate() {
        for (dir in listOf("files", "cache", "code_cache", "no_backup", "no_backup/vault", "shared_prefs", "databases")) {
            assertTrue(dir, isPrivate("$data/$dir/x"))
        }
        assertTrue(isPrivate(data))
    }

    @Test fun aSiblingWithTheSameStartIsNotPrivate() {
        assertFalse(isPrivate("${data}2/files/x"))
        assertFalse(isPrivate("/data/user/0/com.other.app/files/x"))
        assertFalse(isPrivate("/storage/emulated/0/Download/x"))
        assertFalse(isPrivate("/"))
    }

    @Test fun externalAppSpecificFoldersArePrivateOnEveryVolume() {
        assertTrue(isPrivate("/storage/emulated/0/Android/data/com.beko2210.ordo/files/x"))
        assertTrue(isPrivate("/storage/1234-ABCD/Android/obb/com.beko2210.ordo/main.obb"))
        assertTrue(isPrivate("/storage/emulated/0/android/MEDIA/com.beko2210.ordo"))
        assertFalse(isPrivate("/storage/emulated/0/Android/data/com.beko2210.ordo2/files"))
        assertFalse(isPrivate("/storage/emulated/0/Android/data/com.other/files"))
        assertFalse(isPrivate("/storage/emulated/0/Android/data"))
        assertFalse(isPrivate("/storage/emulated/0/Download/com.beko2210.ordo"))
    }

    @Test fun onlyTheFilesMadeForOtherAppsAreLetThrough() {
        assertFalse(isPrivate("$data/cache/open_cache/report.pdf"))
        assertFalse(isPrivate("$data/cache/ordo-messwerte.csv"))
        assertTrue(isPrivate("$data/cache/open_cache2/report.pdf"))
        assertTrue(isPrivate("$data/cache/other.csv"))
        assertTrue(isPrivate("$data/cache/ordo-messwerte.csv.bak"))
        assertTrue(isPrivate("$data/files/open_cache/x"))
    }

    @Test fun aSymlinkIntoPrivateStorageResolvesToPrivate() {
        val secret = temp.newFolder("private").also { File(it, "prefs.xml").writeText("x") }
        val shared = temp.newFolder("shared")
        val link = File(shared, "link")
        Files.createSymbolicLink(link.toPath(), secret.toPath())
        val roots = listOf(canonicalizeAbsolutePath(secret.path))
        val resolved = canonicalizeAbsolutePath(File(link, "prefs.xml").canonicalPath)
        assertEquals(canonicalizeAbsolutePath(File(secret, "prefs.xml").path), resolved)
        assertTrue(AppPrivateStorage.isPrivate(resolved, roots, names, emptyList()))
        // The unresolved name does not show it, which is why the check resolves first.
        assertFalse(AppPrivateStorage.isPrivate(File(link, "prefs.xml").path, roots, names, emptyList()))
    }

    @Test fun ownProvidersAreRefusedForOtherAppsExceptTheFileProvider() {
        val fileProvider = "com.beko2210.ordo.file_provider"
        val own = listOf(fileProvider, "com.beko2210.ordo.documents", "com.beko2210.ordo.vault", "com.beko2210.ordo.app_provider")
        fun rejected(authority: String?) = ownContentAuthorityRejected(authority, own, fileProvider)
        assertFalse(rejected("com.beko2210.ordo.file_provider"))
        assertTrue(rejected("com.beko2210.ordo.documents"))
        assertTrue(rejected("com.beko2210.ordo.vault"))
        assertTrue(rejected("com.beko2210.ordo.app_provider"))
        assertTrue(rejected("0@com.beko2210.ordo.vault"))
        assertTrue(rejected("0@com.beko2210.ordo.file_provider"))
        assertTrue(rejected("COM.BEKO2210.ORDO.vault"))
        assertFalse(rejected("com.android.providers.downloads.documents"))
        assertFalse(rejected(null))
        assertFalse(rejected(""))
    }

    // Only the authorities the manifest declares are Ordo's; another name that starts like the package is not.
    @Test fun anAuthorityIsOwnOnlyWhenTheManifestDeclaresIt() {
        val own = listOf("com.beko2210.ordo.vault")
        assertFalse(ownContentAuthorityRejected("com.beko2210.ordo.vault.example", own, ""))
        assertFalse(ownContentAuthorityRejected("com.beko2210.ordo", own, ""))
        assertTrue(ownContentAuthorityRejected("com.beko2210.ordo.vault", own, ""))
    }

    @Test fun anUnknownAuthorityListRefusesEveryAuthority() {
        assertTrue(ownContentAuthorityRejected("com.android.providers.downloads.documents", null, ""))
        assertFalse(ownContentAuthorityRejected(null, null, ""))
    }

    @Test fun onlyNamesInsideOpenCacheCountForTheExtractEntry() {
        val cache = temp.newFolder("cache")
        val openCache = File(cache, "open_cache").also { File(it, "open-1").mkdirs() }
        val inside = File(openCache, "open-1/a.zip").also { it.writeText("x") }
        val other = File(cache, "ordo-messwerte.csv").also { it.writeText("x") }
        val link = File(openCache, "open-1/link")
        Files.createSymbolicLink(link.toPath(), other.toPath())
        assertTrue(AppPrivateStorage.isInsideOpenCache(inside.path, openCache.path))
        assertFalse(AppPrivateStorage.isInsideOpenCache(other.path, openCache.path))
        assertFalse(AppPrivateStorage.isInsideOpenCache(File(cache, "x").path, openCache.path))
        assertFalse(AppPrivateStorage.isInsideOpenCache("${openCache.path}/../ordo-messwerte.csv", openCache.path))
        assertFalse(AppPrivateStorage.isInsideOpenCache(link.path, openCache.path))
        assertFalse(AppPrivateStorage.isInsideOpenCache("${openCache.path}/bad\uFFFD", openCache.path))
        assertFalse(AppPrivateStorage.isInsideOpenCache("${openCache.path}/a\u0000b", openCache.path))
    }

    private fun isPrivatePath(path: String, roots: List<String> = listOf(data), shared: List<String> = shareable) =
        AppPrivateStorage.isPrivatePath(path, roots, names, shared)

    @Test fun startFoldersInTheTrashOrOtherAppsAndroidFoldersAreRefused() {
        for (path in listOf(
            "/storage/emulated/0/.OrdoTrash", "/storage/emulated/0/.ordotrash/files/a",
            "/storage/1234-ABCD/.OrdoTrash/info", "/storage/emulated/0/Android/data/other.app/files",
            "/storage/emulated/0/android/OBB/other.app", "/storage/emulated/0/Android/media/other.app/x"
        )) {
            assertTrue(path, AppPrivateStorage.isTrashOrAppSpecific(path))
        }
        for (path in listOf(
            "/storage/emulated/0/Download", "/storage/emulated/0/Android", "/storage/emulated/0/Android/other",
            "/storage/emulated/0/Download/.OrdoTrashNot", "/storage/emulated/0/Notes/Android"
        )) {
            assertFalse(path, AppPrivateStorage.isTrashOrAppSpecific(path))
        }
    }

    @Test fun procSysAndDevArePrivateForEveryCheck() {
        for (path in listOf(
            "/proc", "/proc/self/maps", "/proc/self/environ", "/proc/self/mem", "/proc/thread-self/fd/3",
            "/proc/1234/mem", "/sys/kernel", "/dev/zero", "/data_mirror/data_ce/null/0/com.beko2210.ordo/files/x"
        )) {
            assertTrue(path, isPrivate(path))
            assertTrue(path, isPrivatePath(path))
        }
        // Not resolved yet: only the name as written and the resolved name together see them.
        for (path in listOf(
            "/proc/self/root/proc/self/maps", "/data/../proc/self/maps", "/storage/emulated/0/../../../proc/self/cmdline"
        )) {
            assertTrue(path, isPrivatePath(path))
        }
        assertFalse(isPrivatePath("/procfs-not/x"))
        assertFalse(isPrivatePath("/devices/x"))
    }

    @Test fun aNameWithAReplacedByteIsPrivateBecauseTheOpenedFileMayDiffer() {
        assertTrue(isPrivatePath("/storage/emulated/0/bad\uFFFDlink/prefs.xml"))
    }

    @Test fun aNameThatCannotBeResolvedIsPrivate() {
        assertTrue(isPrivatePath("/storage/emulated/0/a\u0000b"))
    }

    @Test fun aSymlinkAsTheLastNameIntoPrivateStorageIsPrivate() {
        val secret = temp.newFolder("private").also { File(it, "prefs.xml").writeText("x") }
        val link = File(temp.newFolder("shared"), "entry")
        Files.createSymbolicLink(link.toPath(), File(secret, "prefs.xml").toPath())
        assertTrue(isPrivatePath(link.path, roots = listOf(secret.path), shared = emptyList()))
        assertTrue(isPrivatePath(File(link.parentFile, "../shared/entry").path, roots = listOf(secret.path), shared = emptyList()))
    }

    @Test fun aSymlinkedDataRootStillCoversThePrivateFilesAndTheSharedOnes() {
        val real = temp.newFolder("real")
        File(real, "files").mkdirs()
        File(real, "cache/open_cache").mkdirs()
        val link = File(temp.root, "data-link")
        Files.createSymbolicLink(link.toPath(), real.toPath())
        val roots = listOf(link.path)
        val shared = listOf("${link.path}/cache/open_cache", "${link.path}/cache/ordo-messwerte.csv")
        // The checked path resolves to the real folder; both ways to name the root must match.
        assertTrue(isPrivatePath("${real.path}/files/x", roots, shared))
        assertTrue(isPrivatePath("${link.path}/files/x", roots, shared))
        assertTrue(isPrivatePath("${real.path}/cache/other", roots, shared))
        assertFalse(isPrivatePath("${real.path}/cache/open_cache/report.pdf", roots, shared))
        assertFalse(isPrivatePath("${link.path}/cache/open_cache/report.pdf", roots, shared))
        // And the other way round: a root that is itself the real folder, reached through the link.
        assertTrue(isPrivatePath("${link.path}/files/x", listOf(real.path), emptyList()))
        assertFalse(isPrivatePath("${real.path}2/x", roots, shared))
    }

    @Test fun theReviewersEncodedUrisEndUpAtPrivateStorageOrAreRefused() {
        // Triple encoded "d" of "data": Uri.getPath(), percentDecode and URI each decode once.
        val triple = "/file%3A%2F%2F%2F%2564ata%2Fuser%2F0%2Fcom.beko2210.ordo%2Fshared_prefs%2Fprefs.xml"
        val embedded = FileProviderConfinement.embeddedUri(triple)!!
        assertEquals("$data/shared_prefs/prefs.xml", embedded.path)
        assertTrue(isPrivatePath(embedded.path))
        // A byte that is no UTF-8: the check and the open would see different names, so it never gets that far.
        assertNull(FileProviderConfinement.embeddedUri("/file%3A%2F%2F%2Fdir%2Fbad%25FFlink%2Fprefs.xml"))
        assertNull(FileProviderConfinement.embeddedUri("/file%3A%2F%2F%2Fdir%2Fbad%FFlink"))
        // /proc/self/maps is not refused by the form, but is private.
        val maps = FileProviderConfinement.embeddedUri("/file%3A%2F%2F%2Fproc%2Fself%2Fmaps")!!
        assertTrue(isPrivatePath(maps.path))
    }

    // Ordo's own "share" into its Save as: the request path fileProviderUri builds around a file: or remote URI.
    private fun providerPath(uri: String) = "/" + java.net.URLEncoder.encode(uri, "UTF-8").replace("+", "%20")

    @Test fun saveAsTakesOrdosOwnShareOnlyForASharedOrOpenCacheFile() {
        val root = temp.newFolder("data")
        val openCache = File(root, "cache/open_cache").also { File(it, "open-1").mkdirs() }
        val entry = File(openCache, "open-1/entry.txt").also { it.writeText("x") }
        val secret = File(root, "files/secret.txt").also { it.parentFile!!.mkdirs(); it.writeText("x") }
        val csv = File(root, "cache/ordo-messwerte.csv").also { it.writeText("x") }
        val shared = temp.newFolder("storage", "Download")
        val plain = File(shared, "a b.txt").also { it.writeText("x") }
        val link = File(shared, "link.txt")
        Files.createSymbolicLink(link.toPath(), secret.toPath())
        fun accepted(uriPath: String?) =
            AppPrivateStorage.ownShareAccepted(uriPath, openCache.path, listOf(root.path), names)

        assertTrue(accepted(providerPath(plain.toURI().toString())))
        assertTrue(accepted(providerPath(entry.toURI().toString())))
        assertFalse(accepted(providerPath(secret.toURI().toString())))
        assertFalse(accepted(providerPath(csv.toURI().toString())))
        assertFalse(accepted(providerPath(link.toURI().toString())))
        assertFalse(accepted(providerPath("file:///proc/self/maps")))
        assertFalse(accepted(providerPath("file:///storage/emulated/0/Android/data/com.beko2210.ordo/files/a")))
        for (remote in listOf("smb://host/share/a.txt", "sftp://host/a.txt", "ftp://host/a.txt", "davs://host/a.txt")) {
            assertFalse(remote, accepted(providerPath(remote)))
        }
        assertFalse(accepted(providerPath("file:///storage/emulated/0/../../data/user/0/com.beko2210.ordo/a")))
        assertFalse(accepted("/storage/emulated/0/a.txt"))
        assertFalse(accepted(null))
    }
}
