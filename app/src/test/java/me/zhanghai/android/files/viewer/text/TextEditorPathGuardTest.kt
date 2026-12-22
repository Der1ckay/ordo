/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.text

import java.io.File
import java.net.URI
import me.zhanghai.android.files.file.asMimeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextEditorPathGuardTest {
    private val roots = listOf("/storage/emulated/10", "/storage/1234-ABCD")
    private val ownAuthorities = setOf(
        "com.beko2210.ordo.app_provider",
        "com.beko2210.ordo.documents",
        "com.beko2210.ordo.file_provider",
        "com.beko2210.ordo.vault",
        "com.beko2210.ordo.firebaseinitprovider",
        "com.beko2210.ordo.shizuku",
        "com.beko2210.ordo.midword_watch",
        "com.beko2210.ordo.strictmode"
    )

    @Test
    fun allowlistAcceptsOnlyForeignContentAndCanonicalSharedStorageFiles() {
        val cases = listOf(
            "content://other.app/document/42" to "content://other.app/document/42",
            "file:///storage/emulated/10/Download/note.txt" to
                "file:///storage/emulated/10/Download/note.txt",
            "file:///storage/1234-ABCD/Notes/note.txt" to
                "file:///storage/1234-ABCD/Notes/note.txt"
        )
        for ((input, expected) in cases) {
            assertEquals(input, expected, accepted(input)?.uri)
        }
        assertNull(
            allowExternalTextEditorTarget(
                "content://other.app/document/42", roots, ownAuthorities, emptySet(),
                isTrash = { false }, canonicalize = { it }
            )
        )
        assertFalse(accepted("content://other.app/document/42")!!.writable)
        assertTrue(
            accepted("content://other.app/document/42", contentWriteGranted = true)!!.writable
        )
    }

    @Test
    fun contentRulesRequireTheLaunchingGrantAndRejectOrdo() {
        data class Case(
            val name: String,
            val uri: String,
            val readGranted: Boolean = true,
            val accepted: Boolean
        )
        val cases = listOf(
            Case("launch read grant", "content://other.app/document/42", accepted = true),
            Case(
                "a file in a folder Ordo holds a tree for",
                "content://other.app/document/primary%3ANotes%2Fnote.txt", accepted = true
            ),
            Case(
                "missing launch read grant", "content://other.app/document/42",
                readGranted = false, accepted = false
            ),
            Case(
                "Ordo package prefix", "content://com.beko2210.ordo.future/document/42",
                accepted = false
            ),
            Case(
                "Ordo application id", "content://com.beko2210.ordo/document/42",
                accepted = false
            )
        )
        for (case in cases) {
            val result = accepted(case.uri, contentReadGranted = case.readGranted)
            assertEquals(case.name, case.accepted, result != null)
        }
    }

    @Test
    fun externalStorageDocumentsNeverExposeAndroidPrivateMediaTrees() {
        val base = "content://com.android.externalstorage.documents/document/primary%3A"
        val cases = listOf(
            "Download%2Fnote.txt" to true,
            "Android%2Fdata%2Fother.app%2Fsecret" to false,
            "android%2FOBB%2Fother.app%2Fsecret" to false,
            "AnDrOiD%2FmEdIa%2Fother.app%2Fsecret" to false,
            "Download%2F..%2FAndroid%2Fdata%2Fx" to false,
            "Android%2Fdatabase%2Fnote.txt" to true
        )
        for ((documentId, expected) in cases) {
            assertEquals(documentId, expected, accepted(base + documentId) != null)
        }
        val tree = "content://com.android.externalstorage.documents/tree/primary%3AAndroid%2Fdata"
        assertNull(accepted(tree))
    }

    @Test
    fun uriAndVolumeEdgeCasesStayStrictWhilePathsMayContainSpacesAndBrackets() {
        val encoded = URI(
            "content", "other.app", "/files/My Notes [1].txt", "q=a b", null
        ).toASCIIString()
        assertEquals(encoded, accepted(encoded)?.uri)
        val cases = listOf(
            "file:///storage/emulated/10//Android/data/secret" to roots,
            "file:///storage/emulated/10/Download/a\u0000b.txt" to roots,
            "file:///storage/emulated/10/Download/note.txt" to listOf("")
        )
        for ((uri, caseRoots) in cases) {
            assertNull(uri, accepted(uri, storageRoots = caseRoots))
        }
    }

    @Test
    fun everyReviewedBypassIsRefused() {
        val ownFileProvider = "content://com.beko2210.ordo.file_provider/"
        val refused = listOf(
            "content://com.beko2210.ordo.file_provider/file%3A%2F%2F%2Fdata%2Fdata%2Fsecret",
            ownFileProvider + "content%3A%2F%2Fcom.beko2210.ordo.file_provider%2Ffile%253A%252F%252F%252Fdata%252Fdata%252Fsecret",
            ownFileProvider + "content%3A%2F%2Fcom.beko2210.ordo.vault%2Ftoken",
            ownFileProvider + "archive%3A%2F%2F%2Fdata%2Fdata%2Fsecret",
            "content://com.beko2210.ordo.vault/token",
            "content://0@com.beko2210.ordo.vault/token",
            "content://0@com.beko2210.ordo.file_provider/file",
            "content://other%2Eapp/document/42",
            "content://other.app:80/document/42",
            "file:/storage/emulated/10/note.txt",
            "file://localhost/storage/emulated/10/note.txt",
            "file:///storage/emulated/10/Download/../Android/data/secret",
            "file:///storage/emulated/10/android/data/other.app/secret",
            "file:///storage/emulated/10/Android/OBB/other.app/secret",
            "file:///storage/1234-ABCD/aNdRoId/MeDiA/other.app/secret",
            "file:///proc/self/environ",
            "file:///sys/kernel/notes",
            "file:///data/user/10/com.beko2210.ordo/files/secret",
            "archive:///storage/emulated/10/archive.zip!/note.txt",
            "/storage/emulated/10/relative.txt",
            "content:other.app/document/42",
            "CONTENT://other.app/document/42"
        )
        for (input in refused) {
            assertNull(input, accepted(input))
        }
        for (authority in ownAuthorities) {
            assertNull(authority, accepted("content://$authority/document/42"))
            assertNull(authority, accepted("content://0@$authority/document/42"))
        }
    }

    @Test
    fun externalFileTargetsAreReadOnlyAndNeverInTheTrash() {
        val note = accepted("file:///storage/emulated/10/Download/note.txt")!!
        assertFalse(note.writable)
        assertNull(accepted("file:///storage/emulated/10/.OrdoTrash/files/note.txt"))
    }

    @Test
    fun encodingKeepsEscapesAndQuotesOnlyIllegalCharacters() {
        assertEquals(
            "/document/primary%3ANotes%2FMy%20Notes%20%5B1%5D.txt",
            encodeIllegalUriCharacters("/document/primary%3ANotes%2FMy Notes [1].txt")
        )
        assertEquals("a%2Fb%25zz%C3%A4", encodeIllegalUriCharacters("a%2Fb%zzä"))
        assertEquals("q=a%20b&x=%7B", encodeIllegalUriCharacters("q=a b&x={"))
        URI("content://other.app" + encodeIllegalUriCharacters("/d/a b%2Fc[1]"))
    }

    @Test
    fun canonicalPathMustRemainInsideAnAllowedVolume() {
        assertNull(accepted("file:///storage/emulated/10/link") { "/data/user/10/secret" })
        assertNull(accepted("file:///storage/emulated/10/link") { null })
        assertEquals(
            "/storage/emulated/10/Notes/real.txt",
            accepted("file:///storage/emulated/10/link") {
                "/storage/emulated/10/Notes/real.txt"
            }?.canonicalPath
        )
    }

    @Test
    fun editorOnlyClaimsItsSpecificInternalMimeTypes() {
        assertTrue("text/plain".asMimeType().isTextEditorType())
        assertTrue("application/json".asMimeType().isTextEditorType())
        assertTrue("application/xml".asMimeType().isTextEditorType())
        assertTrue("text/xml".asMimeType().isTextEditorType())
        assertTrue("text/javascript".asMimeType().isTextEditorType())
        assertTrue("text/markdown".asMimeType().isTextEditorType())
        assertTrue("text/css".asMimeType().isTextEditorType())
        assertTrue("text/x-python".asMimeType().isTextEditorType())
        assertFalse("text/html".asMimeType().isTextEditorType())
        assertFalse("text/vcard".asMimeType().isTextEditorType())
        assertFalse("text/calendar".asMimeType().isTextEditorType())
        assertFalse("text/csv".asMimeType().isTextEditorType())
    }

    // canonicalize last, so a trailing lambda in the tests reaches it.
    private fun accepted(
        value: String,
        storageRoots: List<String> = roots,
        contentReadGranted: Boolean = true,
        contentWriteGranted: Boolean = false,
        isTrash: (String) -> Boolean = { "/.OrdoTrash/" in it },
        canonicalize: (String) -> String? = { File(it).toPath().normalize().toString() }
    ): ExternalTextEditorTarget? =
        allowExternalTextEditorTarget(
            value, storageRoots, ownAuthorities, setOf("com.beko2210.ordo"),
            contentReadGranted, contentWriteGranted, isTrash, canonicalize
        )
}
