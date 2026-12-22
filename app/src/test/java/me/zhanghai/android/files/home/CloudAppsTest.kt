/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CloudAppsTest {
    private fun source(path: String): String =
        sequenceOf("src/main", "app/src/main").map { File(System.getProperty("user.dir")!!, "$it/$path") }
            .first { it.exists() }.readText()

    @Test
    fun noKnownAppInstalledOffersNothing() {
        assertEquals(emptyList<String>(), offeredCloudApps(emptySet()))
        assertEquals(emptyList<String>(), offeredCloudApps(setOf("com.example.notes", "com.android.chrome")))
    }

    @Test
    fun onlyInstalledKnownAppsAreOfferedInTheFixedOrder() {
        val installed = linkedSetOf(
            "com.box.android", "com.example.notes", "com.microsoft.skydrive", "com.google.android.apps.docs"
        )
        assertEquals(
            listOf("com.google.android.apps.docs", "com.microsoft.skydrive", "com.box.android"),
            offeredCloudApps(installed)
        )
    }

    @Test
    fun everyKnownAppInstalledOffersAllOfThemOnce() {
        assertEquals(CLOUD_APP_PACKAGES, offeredCloudApps(CLOUD_APP_PACKAGES.reversed().toSet()))
        assertEquals(CLOUD_APP_PACKAGES.size, CLOUD_APP_PACKAGES.toSet().size)
    }

    // On Android 11+ an app is only seen when the manifest names it; a package missing there would never be listed.
    @Test
    fun manifestQueriesNameExactlyTheKnownApps() {
        val queries = source("AndroidManifest.xml").substringAfter("<queries>").substringBefore("</queries>")
        val declared = Regex("<package android:name=\"([^\"]+)\"").findAll(queries).map { it.groupValues[1] }
        assertEquals(CLOUD_APP_PACKAGES, declared.toList())
    }

    // The tile only starts other apps: it must not be a reason for the broad "see all apps" permission.
    @Test
    fun theSheetNeverListsAllInstalledApps() {
        val sheet = source("java/me/zhanghai/android/files/home/CloudAppsSheet.kt")
        assertFalse(sheet.contains("getInstalledPackages") || sheet.contains("getInstalledApplications"))
    }
}
