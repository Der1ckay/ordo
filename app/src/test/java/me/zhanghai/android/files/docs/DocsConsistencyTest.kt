/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.docs

import me.zhanghai.android.files.BuildConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.File
import java.io.StringReader
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * README.md and docs/KI-BEFEHLE.md must say what the code does. When a fact here changes in the code, the docs
 * have to change with it, or this test fails.
 */
class DocsConsistencyTest {
    private val repo = File(System.getProperty("user.dir")!!).let { if (File(it, "README.md").exists()) it else it.parentFile!! }
    private val readme = File(repo, "README.md").readText()
    private val readmeDe = File(repo, "README.de.md").readText()

    @Test
    fun readmeScreenshotsExist() {
        Regex("src=\"(docs/[^\"]+)\"").findAll(readme + readmeDe).forEach {
            assertTrue("missing ${it.groupValues[1]}", File(repo, it.groupValues[1]).exists())
        }
    }

    @Test
    fun websiteImagesExist() {
        for (page in listOf("docs/index.html", "docs/en/index.html")) {
            val dir = File(repo, page).parentFile!!
            Regex("(?:src|poster)=\"((?:\\.\\./)?media/[^\"]+)\"").findAll(File(repo, page).readText()).forEach {
                assertTrue("$page: missing ${it.groupValues[1]}", File(dir, it.groupValues[1]).exists())
            }
        }
    }

    @Test
    fun readmeVersionAndAndroidMatchTheBuild() {
        assertTrue(readme.contains("version ${BuildConfig.VERSION_NAME}"))
        assertTrue(readme.contains("Android-7.0%2B"))
    }

    // Each foreground service type needs its own permission (API 34+ throws without it), and the Play
    // declaration doc must name the type the manifest really declares.
    @Test
    fun foregroundServiceTypesHavePermissionAndPlayDoc() {
        val manifest = File(repo, "app/src/main/AndroidManifest.xml").readText()
        val playDoc = File(repo, "docs/PLAY-BERECHTIGUNGEN.md").readText()
        val services = Regex("""\.(\w+Service)"\s+android:foregroundServiceType="(\w+)"""").findAll(manifest).toList()
        assertTrue("no foreground service found in the manifest", services.isNotEmpty())
        services.forEach {
            val (service, type) = it.destructured
            val permission = "FOREGROUND_SERVICE_" + type.replace(Regex("([a-z])([A-Z])"), "$1_$2").uppercase(Locale.ROOT)
            assertTrue("manifest must declare $permission", manifest.contains("android.permission.$permission\""))
            assertTrue("PLAY-BERECHTIGUNGEN.md must list $service as $type", playDoc.contains("$service` | `$type`"))
        }
    }

    // The Play permission inventory has to name every permission and every exported component the app
    // manifest declares, inside the two section-1 tables. A mention anywhere else in the file, including the
    // "Nicht im App-Manifest" list and the exported="false" prose, does not count. Library entries live in the
    // merged manifest and are not part of this check.
    @Test
    fun playDocNamesEveryAppPermissionAndExportedComponent() {
        val manifest = File(repo, "app/src/main/AndroidManifest.xml").readText()
        val playDoc = File(repo, "docs/PLAY-BERECHTIGUNGEN.md").readText()
        val permissions = manifestPermissions(manifest)
        assertTrue("no uses-permission in the app manifest", permissions.isNotEmpty())
        val permissionTable = sectionTable(playDoc, "### Berechtigungen")
        permissions.forEach { name ->
            val short = name.substringAfterLast('.')
            assertTrue("permission table must name $name", backticked(permissionTable, short))
        }
        val exported = exportedComponents(manifest)
        assertTrue("no exported component in the app manifest", exported.isNotEmpty())
        val exportedTable = sectionTable(playDoc, """### Exportierte Komponenten (`android:exported="true"`)""")
        exported.forEach { name ->
            val short = name.substringAfterLast('.')
            assertTrue("exported-component table must name $name", backticked(exportedTable, short))
        }
    }

    @Test
    fun aNameOnlyInTheNotInManifestListDoesNotCount() {
        val doc = """
            ### Berechtigungen

            | Berechtigung | Anmerkung |
            | --- | --- |
            | `INTERNET` | — |
            | `FOREGROUND_SERVICE_DATA_SYNC` | — |

            Nicht im App-Manifest: `ACCESS_FINE_LOCATION`, `READ_MEDIA_IMAGES`

            ### Berechtigungen aus Bibliotheken
        """.trimIndent()
        val table = sectionTable(doc, "### Berechtigungen")
        assertTrue(backticked(table, "INTERNET"))
        assertFalse(
            "a name only in the not-in-manifest list must not count",
            backticked(table, "ACCESS_FINE_LOCATION")
        )
        assertFalse(
            "FOREGROUND_SERVICE must not match FOREGROUND_SERVICE_DATA_SYNC",
            backticked(table, "FOREGROUND_SERVICE")
        )
    }

    @Test
    fun aNameOnlyInTheNotExportedProseDoesNotCount() {
        val doc = """
            ### Exportierte Komponenten (`android:exported="true"`)

            | Komponente | Filter |
            | --- | --- |
            | `home.HomeActivity` | MAIN |

            `exported="false"`: `home.OnboardingActivity`

            ### `<queries>`
        """.trimIndent()
        val table = sectionTable(doc, """### Exportierte Komponenten (`android:exported="true"`)""")
        assertTrue(backticked(table, "HomeActivity"))
        assertFalse(backticked(table, "OnboardingActivity"))
    }

    @Test
    fun manifestParseSkipsCommentsRemovesAndReadsSdk23() {
        val xml = """
            <manifest xmlns:android="http://schemas.android.com/apk/res/android" xmlns:tools="http://schemas.android.com/tools">
                <uses-permission android:name="android.permission.INTERNET" />
                <!-- <uses-permission android:name="android.permission.CAMERA" /> -->
                <uses-permission android:name="android.permission.NFC" tools:node="remove" />
                <uses-permission-sdk-23 android:name="android.permission.ACCESS_COARSE_LOCATION" />
                <activity android:name=".Visible" android:exported="true" />
                <activity android:name=".Hidden" android:exported="false" />
                <provider android:name=".Removed" android:exported="true" tools:node="remove" />
            </manifest>
        """.trimIndent()
        val permissions = manifestPermissions(xml)
        assertTrue(permissions.contains("android.permission.INTERNET"))
        assertTrue(permissions.contains("android.permission.ACCESS_COARSE_LOCATION"))
        assertFalse(permissions.contains("android.permission.CAMERA"))
        assertFalse(permissions.contains("android.permission.NFC"))
        val exported = exportedComponents(xml)
        assertTrue(exported.contains(".Visible"))
        assertFalse(exported.contains(".Hidden"))
        assertFalse(exported.contains(".Removed"))
    }

    private fun manifestPermissions(xml: String): List<String> {
        val doc = parseManifest(xml)
        val names = mutableListOf<String>()
        for (tag in listOf("uses-permission", "uses-permission-sdk-23")) {
            val nodes = doc.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val element = nodes.item(i) as Element
                if (element.getAttribute("tools:node") == "remove") continue
                val name = element.getAttribute("android:name")
                if (name.isNotEmpty()) names += name
            }
        }
        return names
    }

    private fun exportedComponents(xml: String): List<String> {
        val doc = parseManifest(xml)
        val names = mutableListOf<String>()
        for (tag in listOf("activity", "activity-alias", "service", "receiver", "provider")) {
            val nodes = doc.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val element = nodes.item(i) as Element
                if (element.getAttribute("tools:node") == "remove") continue
                if (element.getAttribute("android:exported") != "true") continue
                val name = element.getAttribute("android:name")
                if (name.isNotEmpty()) names += name
            }
        }
        return names
    }

    private fun parseManifest(xml: String): org.w3c.dom.Document {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        factory.isExpandEntityReferences = false
        return factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
    }

    /** The first markdown table under a heading, and nothing after it. */
    private fun sectionTable(doc: String, heading: String): String {
        val lines = doc.lines()
        val start = lines.indexOfFirst { it.trim() == heading }
        check(start >= 0) { "heading missing: $heading" }
        val table = mutableListOf<String>()
        var seen = false
        for (line in lines.drop(start + 1)) {
            if (line.startsWith("|")) {
                seen = true
                table += line
            } else if (seen) {
                break
            }
        }
        check(table.isNotEmpty()) { "table missing under $heading" }
        return table.joinToString("\n")
    }

    private fun backticked(table: String, short: String): Boolean =
        Regex("""`(?:[\w.]+\.)?${Regex.escape(short)}`""").containsMatchIn(table)
}
