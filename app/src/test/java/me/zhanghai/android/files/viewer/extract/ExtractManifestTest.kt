/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.extract

import me.zhanghai.android.files.file.asMimeType
import me.zhanghai.android.files.file.isSupportedArchive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The chooser's "Extract" entry must offer exactly the types of the archive viewer, and only real archives. */
class ExtractManifestTest {
    private val manifest = File(System.getProperty("user.dir")!!)
        .let { if (File(it, "src/main/AndroidManifest.xml").exists()) it else File(it, "app") }
        .let { File(it, "src/main/AndroidManifest.xml").readText() }

    private fun mimeTypes(block: String): List<String> =
        Regex("""android:mimeType="([^"]+)"""").findAll(block).map { it.groupValues[1] }.toList()

    private val extractBlock: String
        get() {
            val start = manifest.indexOf("viewer.extract.ExtractActivity")
            return manifest.substring(start, manifest.indexOf("</activity>", start))
        }

    private val viewerBlock: String
        get() {
            val start = manifest.indexOf("""android:label="@string/archive_viewer_title"""")
            return manifest.substring(start, manifest.indexOf("</intent-filter>", start))
        }

    @Test
    fun offersTheTypesOfTheArchiveViewer() {
        assertTrue(mimeTypes(viewerBlock).isNotEmpty())
        assertEquals(mimeTypes(viewerBlock).sorted(), mimeTypes(extractBlock).sorted())
    }

    @Test
    fun offersOnlySupportedArchivesAndOnlyView() {
        mimeTypes(extractBlock).forEach { assertTrue(it, it.asMimeType().isSupportedArchive) }
        assertEquals(1, Regex("""<action android:name""").findAll(extractBlock).count())
        assertTrue(extractBlock.contains("android.intent.action.VIEW"))
        assertFalse(extractBlock.contains("LAUNCHER"))
    }
}
