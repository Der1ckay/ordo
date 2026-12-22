/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

/**
 * The cloud storage apps the Cloud tile can open, in the order they are listed. Ordo only starts them; it has no
 * cloud access of its own. Each name is the app's id on Google Play, and the manifest's <queries> block lists the
 * same ones (CloudAppsTest keeps the two equal), so finding them does not lean on QUERY_ALL_PACKAGES.
 */
val CLOUD_APP_PACKAGES = listOf(
    "com.google.android.apps.docs", // Google Drive
    "com.microsoft.skydrive", // OneDrive
    "com.dropbox.android", // Dropbox
    "com.nextcloud.client", // Nextcloud
    "com.owncloud.android", // ownCloud
    "mega.privacy.android.app", // MEGA
    "com.pcloud.pcloud", // pCloud
    "me.proton.android.drive", // Proton Drive
    "com.box.android" // Box
)

/** The known cloud apps among [installed], in the fixed order above; anything else on the device is left out. */
fun offeredCloudApps(installed: Set<String>): List<String> = CLOUD_APP_PACKAGES.filter { it in installed }
