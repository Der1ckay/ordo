/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.file

import android.net.Uri
import java8.nio.file.Paths
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.BuildConfig
import me.zhanghai.android.files.provider.linux.LinuxFileSystemProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class HandedOutUrisTest {
    companion object {
        @JvmStatic
        @BeforeClass
        fun installLinuxProvider() {
            runCatching { FileSystemProvider.installDefaultProvider(LinuxFileSystemProvider) }
        }
    }

    private val context get() = RuntimeEnvironment.getApplication()

    // The system skips the sender's grant check when Ordo owns the provider: a URI any app made up is refused.
    @Test fun saveAsRefusesAnOwnUriOrdoNeverHandedOut() {
        val forged = Uri.Builder().scheme("content").authority(BuildConfig.FILE_PROVIDIER_AUTHORITY)
            .path(Uri.encode("file:///storage/emulated/0/Download/forged.txt")).build().toString()
        assertTrue(context.appPrivateUriRejected(forged, allowOwnShare = true))
    }

    @Test fun saveAsTakesAnOwnUriOrdoHandedOutForASharedFile() {
        val shared = Paths.get("/storage/emulated/0/Download/shared.txt").fileProviderUri.toString()
        assertFalse(context.appPrivateUriRejected(shared, allowOwnShare = true))
        assertTrue(context.appPrivateUriRejected(shared))
    }

    @Test fun aHandedOutPrivateFileIsStillRefused() {
        val private = Paths.get(context.filesDir.path, "secret.txt").fileProviderUri.toString()
        assertTrue(context.appPrivateUriRejected(private, allowOwnShare = true))
    }
}
