/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import de.psdev.licensesdialog.LicenseResolver
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The licenses dialog only knows its own licence names and throws on any other, closing the dialog's screen. */
class LicensesTest {
    private val notices = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(File("src/main/res/raw/licenses.xml")).getElementsByTagName("license")
        .let { nodes -> (0 until nodes.length).map { nodes.item(it).textContent.trim() } }

    @Test
    fun everyLicenceNameIsOneTheDialogKnows() {
        val unknown = notices.filter { name -> runCatching { LicenseResolver.read(name) }.isFailure }.toSet()
        assertEquals(emptySet<String>(), unknown)
    }

    @Test
    fun thePictureAiModelsAndTheirRuntimeAreListed() {
        val names = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/raw/licenses.xml")).getElementsByTagName("name")
            .let { nodes -> (0 until nodes.length).map { nodes.item(it).textContent } }
        listOf("ONNX Runtime", "MobileSAM", "U-2-Net", "BiRefNet", "MI-GAN", "LaMa", "Real-ESRGAN").forEach { model ->
            assertTrue("$model missing", names.any { it.startsWith(model) })
        }
    }
}
